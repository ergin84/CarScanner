package it.ergin.obdscanner.service

import android.app.*
import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import dagger.hilt.android.AndroidEntryPoint
import it.ergin.obdscanner.BuildConfig
import it.ergin.obdscanner.MainActivity
import it.ergin.obdscanner.R
import it.ergin.obdscanner.data.AppPreferences
import it.ergin.obdscanner.data.SessionDao
import it.ergin.obdscanner.data.SessionEntity
import it.ergin.obdscanner.dpf.DpfMonitor
import it.ergin.obdscanner.dpf.RegenDetector
import it.ergin.obdscanner.dpf.RegenPhase
import it.ergin.obdscanner.elm.ElmSession
import it.ergin.obdscanner.logging.RawTrafficLogger
import it.ergin.obdscanner.obd.ConnectionState
import it.ergin.obdscanner.obd.Dtc
import it.ergin.obdscanner.obd.DtcDescriptions
import it.ergin.obdscanner.obd.DtcService
import it.ergin.obdscanner.obd.ReadinessDecoder
import it.ergin.obdscanner.obd.PidDiscovery
import it.ergin.obdscanner.obd.VehicleInfoService
import it.ergin.obdscanner.obd.pid.ManufacturerPids
import it.ergin.obdscanner.obd.pid.PidDefinition
import it.ergin.obdscanner.obd.pid.PidPriority
import it.ergin.obdscanner.obd.pid.StandardPids
import it.ergin.obdscanner.polling.LiveDataRepository
import it.ergin.obdscanner.polling.PollingScheduler
import it.ergin.obdscanner.transport.BluetoothSppTransport
import it.ergin.obdscanner.transport.ObdTransport
import it.ergin.obdscanner.trips.TripDao
import it.ergin.obdscanner.trips.TripRecorder
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject

private const val CHANNEL_OBD = "obd_status"
private const val CHANNEL_REGEN = "regen_alerts"
private const val NOTIF_ID_OBD = 1
private const val NOTIF_ID_REGEN = 2

/** Ogni quanto rileggere spia MIL e DTC durante la sessione. */
private const val DTC_CHECK_INTERVAL_MS = 60_000L

/** Controllo periodico motore spento / centralina silenziosa per chiudere i viaggi. */
private const val TRIP_TICK_MS = 5_000L

/**
 * Possiede connessione Bluetooth, sessione ELM e polling. La UI lo comanda con
 * [connectIntent] / [disconnectIntent] e ne osserva lo stato tramite [ConnectionRepository].
 */
@AndroidEntryPoint
class ObdForegroundService : Service() {

    companion object {
        private const val ACTION_CONNECT = "it.ergin.obdscanner.action.CONNECT"
        private const val ACTION_DISCONNECT = "it.ergin.obdscanner.action.DISCONNECT"
        private const val EXTRA_DEVICE_ADDRESS = "device_address"

        fun connectIntent(context: Context, deviceAddress: String): Intent =
            Intent(context, ObdForegroundService::class.java)
                .setAction(ACTION_CONNECT)
                .putExtra(EXTRA_DEVICE_ADDRESS, deviceAddress)

        fun disconnectIntent(context: Context): Intent =
            Intent(context, ObdForegroundService::class.java).setAction(ACTION_DISCONNECT)
    }

    /** Null se il dispositivo non ha il Bluetooth. */
    @JvmField @Inject var bluetoothAdapter: BluetoothAdapter? = null
    @Inject lateinit var connectionRepository: ConnectionRepository
    @Inject lateinit var vehicleStatusRepository: VehicleStatusRepository
    @Inject lateinit var liveDataRepository: LiveDataRepository
    @Inject lateinit var regenDetector: RegenDetector
    @Inject lateinit var dpfMonitor: DpfMonitor
    @Inject lateinit var appPreferences: AppPreferences
    @Inject lateinit var sessionDao: SessionDao
    @Inject lateinit var tripDao: TripDao
    @Inject lateinit var elmGateway: ElmGateway

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private var transport: ObdTransport? = null
    private var rawLogger: RawTrafficLogger? = null
    private var pollingScheduler: PollingScheduler? = null
    private var connectJob: Job? = null
    private var currentSessionId: Long? = null
    private var tripRecorder: TripRecorder? = null
    private val reconnectDelays = listOf(1000L, 2000L, 5000L, 10000L, 30000L)
    private val dtcDescriptions by lazy { DtcDescriptions.load(this) }
    private val dtcRefreshMutex = Mutex()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannels()
        // La notifica persistente rispecchia sempre lo stato della connessione.
        serviceScope.launch {
            connectionRepository.state.collect { state ->
                notificationManager().notify(NOTIF_ID_OBD, buildObdNotification(statusText(state)))
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Va chiamato subito: dopo startForegroundService() il sistema concede pochi secondi.
        if (!enterForeground()) {
            stopSelf()
            return START_NOT_STICKY
        }
        when (intent?.action) {
            ACTION_CONNECT -> {
                val address = intent.getStringExtra(EXTRA_DEVICE_ADDRESS)
                if (address != null) connect(address) else disconnect()
            }
            ACTION_DISCONNECT -> disconnect()
            // Intent null = riavvio START_STICKY dopo che il sistema ha ucciso il processo.
            null -> serviceScope.launch {
                val last = appPreferences.lastDeviceAddress.first()
                if (last != null) connect(last) else disconnect()
            }
        }
        return START_STICKY
    }

    private fun connect(deviceAddress: String) {
        val adapter = bluetoothAdapter
        if (adapter == null) {
            // Inutile riprovare: senza Bluetooth il backoff girerebbe all'infinito.
            connectionRepository.setState(ConnectionState.Error("Bluetooth non disponibile su questo dispositivo"))
            stopForeground(STOP_FOREGROUND_DETACH)
            stopSelf()
            return
        }
        val previous = connectJob
        connectJob = serviceScope.launch {
            previous?.cancelAndJoin()
            var attempt = 0
            while (isActive) {
                try {
                    runSession(adapter, deviceAddress)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Se eravamo connessi la connessione è caduta: il backoff riparte da capo.
                    if (connectionRepository.state.value is ConnectionState.Connected) attempt = 0
                    val wait = reconnectDelays.getOrElse(attempt) { reconnectDelays.last() }
                    attempt++
                    val reason = e.message ?: e.javaClass.simpleName
                    rawLogger?.logEvent("CONNECTION_LOST", reason)
                    connectionRepository.setState(
                        ConnectionState.Error("$reason — nuovo tentativo tra ${wait / 1000} s")
                    )
                    teardownSession()
                    delay(wait)
                    continue
                } finally {
                    teardownSession()
                }
            }
        }
    }

    /**
     * Una sessione completa: socket → init ELM → info veicolo → discovery → polling.
     * Non ritorna finché la connessione è attiva; esce con eccezione se cade.
     */
    private suspend fun runSession(adapter: BluetoothAdapter, deviceAddress: String): Unit = coroutineScope {
        connectionRepository.setState(ConnectionState.Connecting)
        val device = adapter.getRemoteDevice(deviceAddress)
        val t = BluetoothSppTransport(adapter, device)
        transport = t
        t.connect()

        // Log grezzo creato solo a socket aperto: i tentativi falliti non lasciano file vuoti.
        val logger = if (appPreferences.autoLog.first()) {
            val label = try {
                device.name ?: "?"
            } catch (_: SecurityException) {
                "?"
            }
            runCatching {
                RawTrafficLogger.create(this@ObdForegroundService, "$label $deviceAddress", BuildConfig.VERSION_NAME)
            }.getOrNull()
        } else {
            null
        }
        rawLogger = logger

        connectionRepository.setState(ConnectionState.Initializing)
        val session = ElmSession(t, logger)
        val initResult = session.initialize().getOrThrow()
        logger?.logEvent("PROTOCOL", initResult.protocol)
        logger?.logEvent("BATTERY_ATRV", initResult.batteryVoltage)
        val vehicleInfo = VehicleInfoService(session).readAll()
        logger?.logEvent("VIN", vehicleInfo.vin ?: "non letto")

        appPreferences.setLastDeviceAddress(deviceAddress)
        connectionRepository.setInfo(
            ConnectionInfo(
                protocol = initResult.protocol,
                batteryVoltage = initResult.batteryVoltage,
                vin = vehicleInfo.vin,
            )
        )
        connectionRepository.setState(ConnectionState.Connected(initResult.protocol))

        currentSessionId = sessionDao.insert(
            SessionEntity(
                startMs = System.currentTimeMillis(),
                endMs = null,
                vin = vehicleInfo.vin,
                protocol = initResult.protocol,
                kmStart = null,
                kmEnd = null,
                logFileName = logger?.file?.name,
                logFileSizeBytes = null,
            )
        )
        // TODO(milestone 4): log dei valori decodificati (formato long di CLAUDE.md §8).

        val supportedPidHexes = PidDiscovery(session).discoverMode01()
        logger?.logEvent("SUPPORTED_PIDS_01", supportedPidHexes.sorted().joinToString(" "))
        val standardPids: List<PidDefinition> = StandardPids.ALL.filter {
            it.pid.uppercase() in supportedPidHexes
        }
        // PID supportati ma senza decoder: interrogati lo stesso (lentamente) così la
        // risposta grezza finisce nel log e si può capire cosa contengono.
        val knownHexes = standardPids.map { it.pid.uppercase() }.toSet()
        val rawOnlyPids = supportedPidHexes.filter { it !in knownHexes }.sorted().map { hex ->
            PidDefinition(
                id = "01_$hex",
                mode = "01",
                pid = hex,
                name = "PID 01 $hex (grezzo)",
                unit = "",
                priority = PidPriority.SLOW,
                category = "raw",
                decoder = null,
            )
        }
        val mfrPids = withContext(Dispatchers.IO) { ManufacturerPids.load(this@ObdForegroundService) }

        // Lo scheduler gira in questo scope: un errore di I/O nel polling termina
        // runSession e fa ripartire la riconnessione, invece di far crashare l'app.
        val scheduler = PollingScheduler(session, this)
        val obdPids = standardPids + rawOnlyPids
        scheduler.setActivePids(obdPids + mfrPids)
        pollingScheduler = scheduler
        liveDataRepository.attach(scheduler, this)
        elmGateway.attach(
            session,
            scheduler,
            EcuIdentity(
                vin = vehicleInfo.vin,
                calibrationId = vehicleInfo.calibrationId,
                cvn = vehicleInfo.cvn,
                ecuName = vehicleInfo.ecuName,
                protocol = initResult.protocol,
                supportedPids = supportedPidHexes.sorted(),
            ),
        )
        elmGateway.setActivePids(obdPids + mfrPids)
        scheduler.start()

        // Un DID salvato dal DID Explorer entra subito nel polling, senza riconnettersi.
        launch {
            ManufacturerPids.revision.drop(1).collect {
                val reloaded = withContext(Dispatchers.IO) { ManufacturerPids.load(this@ObdForegroundService) }
                scheduler.setActivePids(obdPids + reloaded)
                elmGateway.setActivePids(obdPids + reloaded)
                logger?.logEvent("MFR_PIDS_RELOADED", reloaded.joinToString(" ") { it.id }.ifEmpty { "nessuno" })
            }
        }

        launch { runDtcMonitor(DtcService(session), ReadinessDecoder(session), logger) }

        // Viaggi per la pagina Statistiche (km e litri integrati da 01 0D e 01 5E).
        val trips = TripRecorder(tripDao, currentSessionId, vehicleInfo.vin) { name, detail ->
            logger?.logEvent(name, detail)
        }
        tripRecorder = trips
        launch {
            while (isActive) {
                delay(TRIP_TICK_MS)
                trips.onTick(System.currentTimeMillis())
            }
        }

        var lastRegenPhase = regenDetector.state.value.phase
        scheduler.readings.collect { reading ->
            trips.onReading(reading)
            regenDetector.onReading(reading)
            dpfMonitor.onReading(reading)
            val phase = regenDetector.state.value.phase
            if (phase != lastRegenPhase) {
                logger?.logEvent("REGEN_PHASE", "$lastRegenPhase -> $phase")
                lastRegenPhase = phase
            }
            updateRegenNotification()
        }
    }

    /**
     * Legge MIL/DTC all'avvio e ogni [DTC_CHECK_INTERVAL_MS]; esegue i comandi della UI.
     * Gli errori di I/O risalgono a runSession e fanno ripartire la riconnessione.
     */
    private suspend fun runDtcMonitor(
        dtcService: DtcService,
        readinessDecoder: ReadinessDecoder,
        logger: RawTrafficLogger?,
    ): Unit = coroutineScope {
        launch {
            vehicleStatusRepository.commands.collect { command ->
                when (command) {
                    DtcCommand.Refresh -> refreshDtcs(dtcService, readinessDecoder, logger)
                    DtcCommand.ClearAll -> {
                        logger?.logEvent("DTC_CLEAR", "richiesto dall'utente")
                        val result = dtcService.clearAll()
                        logger?.logEvent(
                            "DTC_CLEAR_RESULT",
                            result.exceptionOrNull()?.message ?: "OK",
                        )
                        if (result.isFailure) {
                            vehicleStatusRepository.update {
                                it.copy(error = "Cancellazione non riuscita: ${result.exceptionOrNull()?.message}")
                            }
                        }
                        refreshDtcs(dtcService, readinessDecoder, logger)
                    }
                }
            }
        }
        while (isActive) {
            refreshDtcs(dtcService, readinessDecoder, logger)
            delay(DTC_CHECK_INTERVAL_MS)
        }
    }

    private suspend fun refreshDtcs(
        dtcService: DtcService,
        readinessDecoder: ReadinessDecoder,
        logger: RawTrafficLogger?,
    ) = dtcRefreshMutex.withLock {
        vehicleStatusRepository.update { it.copy(isRefreshing = true, error = null) }
        val readiness = readinessDecoder.readSinceCleared()
        fun List<Dtc>.described() = map { it.copy(description = dtcDescriptions.describe(it.code)) }
        val stored = dtcService.readStored().described()
        val pending = dtcService.readPending().described()
        val permanent = dtcService.readPermanent().described()

        val previous = vehicleStatusRepository.status.value
        if (previous.lastCheckMs == null || previous.stored.map { it.code } != stored.map { it.code }) {
            logger?.logEvent("DTC_STORED", stored.joinToString(" ") { it.code }.ifEmpty { "nessuno" })
        }
        if (previous.lastCheckMs == null || previous.pending.map { it.code } != pending.map { it.code }) {
            logger?.logEvent("DTC_PENDING", pending.joinToString(" ") { it.code }.ifEmpty { "nessuno" })
        }
        if (readiness != null && readiness.milOn != previous.milOn) {
            logger?.logEvent("MIL", if (readiness.milOn) "ACCESA" else "spenta")
        }

        vehicleStatusRepository.update {
            it.copy(
                milOn = readiness?.milOn ?: it.milOn,
                reportedDtcCount = readiness?.dtcCount ?: it.reportedDtcCount,
                stored = stored,
                pending = pending,
                permanent = permanent,
                readiness = readiness ?: it.readiness,
                lastCheckMs = System.currentTimeMillis(),
                isRefreshing = false,
            )
        }
    }

    /** Rilascia socket e polling. Idempotente, eseguito anche durante la cancellazione. */
    private suspend fun teardownSession() = withContext(NonCancellable) {
        // Chiude il viaggio in corso prima di chiudere il log (l'evento TRIP_END ci finisce dentro).
        tripRecorder?.let { recorder ->
            tripRecorder = null
            runCatching { recorder.finish(System.currentTimeMillis()) }
        }
        // Rigenerazione attiva → INTERROTTA e salvata nello storico.
        runCatching { dpfMonitor.onSessionEnd() }
        elmGateway.detach()
        pollingScheduler?.stop()
        pollingScheduler = null
        transport?.close()
        transport = null
        val logFile = rawLogger?.file
        rawLogger?.close()
        rawLogger = null
        // Chiude la sessione in Room: ora di fine e dimensione del log.
        currentSessionId?.let { id ->
            currentSessionId = null
            runCatching {
                sessionDao.getById(id)?.let { session ->
                    sessionDao.update(
                        session.copy(endMs = System.currentTimeMillis(), logFileSizeBytes = logFile?.length())
                    )
                }
            }
        }
        liveDataRepository.clear()
        connectionRepository.setInfo(null)
        vehicleStatusRepository.update { it.copy(isRefreshing = false) }
    }

    private fun disconnect() {
        val job = connectJob
        connectJob = null
        serviceScope.launch {
            job?.cancelAndJoin()
            regenDetector.reset()
            vehicleStatusRepository.reset()
            connectionRepository.setState(ConnectionState.Disconnected)
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun updateRegenNotification() {
        val state = regenDetector.state.value
        if (state.phase == RegenPhase.ACTIVE) {
            val durationStr = formatDuration(state.durationMs)
            val notif = buildRegenNotification(
                title = getString(R.string.notifica_regen_in_corso),
                text = getString(R.string.notifica_regen_testo, durationStr),
                ongoing = true,
            )
            notificationManager().notify(NOTIF_ID_REGEN, notif)
        }
    }

    private fun enterForeground(): Boolean = try {
        val notif = buildObdNotification(statusText(connectionRepository.state.value))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID_OBD, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        } else {
            startForeground(NOTIF_ID_OBD, notif)
        }
        true
    } catch (e: Exception) {
        // Es. permesso BLUETOOTH_CONNECT mancante (Android 14+) o avvio da background.
        connectionRepository.setState(
            ConnectionState.Error("Impossibile avviare il servizio: ${e.message ?: e.javaClass.simpleName}")
        )
        false
    }

    private fun statusText(state: ConnectionState): String = when (state) {
        is ConnectionState.Disconnected -> getString(R.string.disconnesso)
        is ConnectionState.Connecting -> getString(R.string.connessione_in_corso)
        is ConnectionState.Initializing -> getString(R.string.inizializzazione)
        is ConnectionState.Connected -> getString(R.string.connesso) + " (${state.protocol})"
        is ConnectionState.Error -> getString(R.string.errore_connessione, state.reason)
    }

    private fun buildObdNotification(statusText: String): Notification {
        val openApp = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val disconnect = PendingIntent.getService(
            this, 1, disconnectIntent(this), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_OBD)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(statusText)
            .setSmallIcon(android.R.drawable.ic_menu_info_details)
            .setContentIntent(openApp)
            .addAction(0, getString(R.string.disconnetti), disconnect)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
    }

    private fun buildRegenNotification(title: String, text: String, ongoing: Boolean): Notification {
        val intent = Intent(this, MainActivity::class.java)
        val pending = PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL_REGEN)
            .setContentTitle(title)
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_menu_info_details)
            .setContentIntent(pending)
            .setOngoing(ongoing)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
    }

    private fun createNotificationChannels() {
        val nm = notificationManager()
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_OBD, getString(R.string.notifica_canale_obd), NotificationManager.IMPORTANCE_LOW)
                .apply { description = getString(R.string.notifica_canale_obd_desc) }
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_REGEN, getString(R.string.notifica_canale_regen), NotificationManager.IMPORTANCE_HIGH)
                .apply { description = getString(R.string.notifica_canale_regen_desc) }
        )
    }

    private fun notificationManager() = getSystemService(NOTIFICATION_SERVICE) as NotificationManager

    private fun formatDuration(ms: Long): String {
        val secs = ms / 1000
        return if (secs >= 60) "${secs / 60} min ${secs % 60} s" else "$secs s"
    }

    override fun onDestroy() {
        connectJob?.cancel()
        elmGateway.detach()
        pollingScheduler?.stop()
        // serviceScope sta per essere cancellato: chiudiamo il socket su uno scope a parte.
        val t = transport
        val logger = rawLogger
        CoroutineScope(Dispatchers.IO).launch {
            t?.close()
            logger?.close()
        }
        transport = null
        rawLogger = null
        serviceScope.cancel()
        liveDataRepository.clear()
        connectionRepository.setInfo(null)
        connectionRepository.setState(ConnectionState.Disconnected)
        super.onDestroy()
    }
}
