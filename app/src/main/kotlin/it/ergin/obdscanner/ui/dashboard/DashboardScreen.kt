package it.ergin.obdscanner.ui.dashboard

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import it.ergin.obdscanner.dpf.RegenPhase
import it.ergin.obdscanner.obd.ConnectionState

/**
 * Cruscotto in stile quadro strumenti: spie, contagiri e tachimetro, barre
 * temperatura/carburante, computer di bordo e avvisi (rigenerazione DPF, errori).
 */
@Composable
fun DashboardScreen(
    onOpenErrors: () -> Unit,
    onOpenDpf: () -> Unit,
    onOpenConnection: () -> Unit,
    viewModel: DashboardViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    // In auto lo schermo deve restare acceso mentre il cruscotto è visibile.
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ClusterColors.Background)
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (state.connection !is ConnectionState.Connected) {
            ConnectionBanner(state.connection, onOpenConnection)
        }
        RegenBanner(state, onOpenDpf)
        ErrorsBanner(state, onOpenErrors)

        WarningLightsRow(state.lights)

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val rpm = state.value("01_0C")
            RoundGauge(
                value = rpm, min = 0.0, max = 5000.0,
                labelEvery = 1000.0, labelDivisor = 1000.0, minorTicksPerLabel = 4,
                redZoneFrom = 4500.0,
                valueText = rpm?.let { "%.0f".format(it) } ?: "–",
                unit = "giri/min", scaleCaption = "x1000",
                modifier = Modifier.weight(1f),
            )
            val speed = state.value("01_0D")
            RoundGauge(
                value = speed, min = 0.0, max = 240.0,
                labelEvery = 40.0, labelDivisor = 1.0, minorTicksPerLabel = 4,
                valueText = speed?.let { "%.0f".format(it) } ?: "–",
                unit = "km/h",
                modifier = Modifier.weight(1f),
            )
        }

        Panel {
            val coolant = state.value("01_05")
            SegmentBarGauge(
                title = "Temperatura liquido",
                value = coolant, min = 40.0, max = 130.0,
                valueText = coolant?.let { "%.0f °C".format(it) } ?: "–",
                lowLabel = "C", highLabel = "H",
                colorFor = { f -> if (f > 0.78f) ClusterColors.Red else ClusterColors.Tick },
            )
            Spacer(Modifier.height(10.dp))
            val fuel = state.value("01_2F")
            SegmentBarGauge(
                title = "Carburante",
                value = fuel, min = 0.0, max = 100.0,
                valueText = fuel?.let { "%.0f %%".format(it) } ?: "–",
                lowLabel = "E", highLabel = "F",
                colorFor = { f -> if (f <= 0.15f) ClusterColors.Amber else ClusterColors.Tick },
            )
        }

        TripComputer(state)

        Text(
            "Spie: la spia motore viene dalla centralina; le altre sono soglie indicative calcolate dall'app.",
            color = ClusterColors.TextSecondary,
            fontSize = 10.sp,
        )
    }
}

@Composable
private fun WarningLightsRow(lights: List<WarningLight>) {
    Panel {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            lights.forEach { WarningLightIcon(it) }
        }
    }
}

@Composable
private fun TripComputer(state: DashboardUiState) {
    val speed = state.value("01_0D")
    val fuelRate = state.value("01_5E")
    val map = state.value("01_0B")
    val baro = state.value("01_33")
    val boostBar = if (map != null && baro != null) (map - baro) / 100.0 else null
    // L/100 km solo in marcia: da fermi il valore non ha senso.
    val per100km = if (fuelRate != null && speed != null && speed > 5) fuelRate / speed * 100 else null

    val items = listOf(
        "T. olio" to state.value("01_5C")?.let { "%.0f °C".format(it) },
        "Turbo" to boostBar?.let { "%+.2f bar".format(it) },
        "Rail" to state.value("01_23")?.let { "%.1f MPa".format(it / 1000) },
        "EGT" to state.value("01_78")?.let { "%.0f °C".format(it) },
        "Consumo" to fuelRate?.let { "%.1f L/h".format(it) },
        "Medio" to per100km?.let { "%.1f L/100".format(it) },
        "Batteria" to state.value("01_42")?.let { "%.2f V".format(it) },
        "Esterna" to state.value("01_46")?.let { "%.0f °C".format(it) },
        "Carico" to state.value("01_04")?.let { "%.0f %%".format(it) },
    )
    Panel {
        items.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                row.forEach { (label, value) ->
                    Column(Modifier.weight(1f)) {
                        Text(label, color = ClusterColors.TextSecondary, fontSize = 11.sp)
                        Text(
                            value ?: "–",
                            color = ClusterColors.TextPrimary,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RegenBanner(state: DashboardUiState, onClick: () -> Unit) {
    val regen = state.regen
    val minutes = regen.durationMs / 60_000
    val egt = state.value("01_78")?.let { " · EGT %.0f °C".format(it) } ?: ""
    when (regen.phase) {
        RegenPhase.ACTIVE -> Banner(
            color = ClusterColors.Amber,
            title = "RIGENERAZIONE DPF IN CORSO",
            text = "Da $minutes min$egt. Se puoi, non spegnere il motore.",
            onClick = onClick,
        )
        RegenPhase.SUSPECTED -> Banner(
            color = ClusterColors.Blue,
            title = "Possibile rigenerazione DPF",
            text = "Temperatura di scarico alta$egt: in attesa di conferma.",
            onClick = onClick,
        )
        RegenPhase.COMPLETED -> Banner(
            color = ClusterColors.Green,
            title = "Rigenerazione DPF completata",
            text = "Durata $minutes min.",
            onClick = onClick,
        )
        RegenPhase.INTERRUPTED -> Banner(
            color = ClusterColors.Red,
            title = "Rigenerazione DPF interrotta",
            text = "Alla prossima occasione fai 15-20 minuti di guida extraurbana.",
            onClick = onClick,
        )
        RegenPhase.NORMAL -> Unit
    }
}

@Composable
private fun ErrorsBanner(state: DashboardUiState, onClick: () -> Unit) {
    val vehicle = state.vehicle
    val stored = vehicle.stored
    val pending = vehicle.pending
    when {
        stored.isNotEmpty() || vehicle.milOn == true -> {
            val count = stored.size.takeIf { it > 0 } ?: vehicle.reportedDtcCount ?: 0
            Banner(
                color = ClusterColors.Red,
                title = if (vehicle.milOn == true) "SPIA MOTORE ACCESA · $count codici" else "$count codici di errore memorizzati",
                text = codesSummary(stored.map { it.code to it.description }),
                onClick = onClick,
            )
        }
        pending.isNotEmpty() -> Banner(
            color = ClusterColors.Amber,
            title = "${pending.size} codici pendenti",
            text = codesSummary(pending.map { it.code to it.description }),
            onClick = onClick,
        )
    }
}

private fun codesSummary(codes: List<Pair<String, String?>>): String {
    val shown = codes.take(3).joinToString("\n") { (code, desc) -> "$code  ${desc ?: ""}".trim() }
    val more = codes.size - 3
    return if (more > 0) "$shown\n+ altri $more" else shown.ifEmpty { "Tocca per i dettagli" }
}

@Composable
private fun ConnectionBanner(connection: ConnectionState, onClick: () -> Unit) {
    val text = when (connection) {
        is ConnectionState.Connecting -> "Connessione in corso…"
        is ConnectionState.Initializing -> "Inizializzazione adattatore…"
        is ConnectionState.Error -> connection.reason
        else -> "Collegati all'adattatore per vedere i dati."
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(ClusterColors.Panel)
            .padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text, color = ClusterColors.TextSecondary, fontSize = 13.sp,
            modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
        TextButton(onClick = onClick) { Text("Connessione", color = ClusterColors.Blue) }
    }
}

@Composable
private fun Banner(color: Color, title: String, text: String, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(color.copy(alpha = 0.18f))
            .clickable(onClick = onClick)
            .padding(12.dp),
    ) {
        Text(title, color = color, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        Text(text, color = ClusterColors.TextPrimary, fontSize = 13.sp)
    }
}

@Composable
private fun Panel(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(ClusterColors.Panel)
            .padding(12.dp),
    ) {
        content()
    }
}
