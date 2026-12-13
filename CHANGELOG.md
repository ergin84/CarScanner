# Changelog

## 2026-12-10 — PID J1979 completi, DID Explorer, DTC altre centraline

### Aggiunto
- **Decoder per 24 PID standard** che il Mondeo supporta e prima erano solo hex: 13, 1C, 24, 3C, 3E, 45, 4C, 4D,
  4E, 51, 5D, 64, 66, 67, 68, 69, 6A, 6D, 70, 71, 77, 7F, 87, 8E, più EGT 78 sensori 2-4 e pressioni DPF 7A
  ingresso/uscita. Ogni formula è testata su risposte reali del log del 2026-12-10 (`ExtendedPidsTest`);
  64/66/6A/70/7F/87/8E coincidono con Car Scanner. `TODO(verify)`: 69 effettivo al minimo, 77, temperatura 6D.
- `PidDefinition`: etichette per valori enumerati (1C, 51), decimali, `format()`.
- **Polling raggruppato**: le definizioni con stessa richiesta (es. 5 valori di 01 64) partono con una sola
  richiesta per ciclo; sospensione NO DATA per richiesta. Pausa del polling per gli strumenti.
- **Header per richiesta** in `ElmSession`: `ATSH` + filtro `ATCRA` solo quando l'header cambia, ritorno a `7DF`
  con `ATAR`. Helper `negativeResponseCode()` per le risposte `7F`.
- **ElmGateway**: accesso condiviso alla sessione del servizio per terminale, DID Explorer e scansione moduli
  (prima il terminale non era collegato a nessuna sessione).
- **Terminale ELM** con header configurabile e lista di comandi *ammessi* (sola lettura): modi 01 02 03 06 07 09
  0A, UDS 19/21/22, AT informativi. Bloccati tra gli altri 04, 08, 10, 11, 14, 27, 28, 2E, 2F, 31, 34-37, 3B, 85.
- **DID Explorer**: scansione 22 su header e intervallo scelti, pausa configurabile, preset di intervalli,
  conteggio risposte negative per NRC, "Monitora" (rilettura in ciclo con byte cambiati evidenziati),
  "Valore cercato" (propone le formule comuni che danno il valore letto in Car Scanner), salvataggio nel file
  utente `filesDir/pids/user.json` (sovrascrive per id i placeholder degli asset; solo i DID marcati come
  verificati entrano nel polling, ricaricato senza riconnettersi).
- Placeholder Ford aggiunti (DID `XXXX`, `verified:false`): soot closed loop, tempo medio tra rigenerazioni,
  stato rigenerazione, distanza DeNOx/DeSOx, giorni dal cambio olio, odometro TCM, temperatura gasolio,
  temperatura aria sovralimentazione, boost desiderato, posizione regolatore turbo; valori Car Scanner in `note`.
- **Errori → Altre centraline**: lettura DTC UDS `19 02 FF` (sola lettura, nessuna cancellazione) di PCM, TCM,
  ABS, RCM, PSCM, IPC, BCM, GWM, APIM e altri indirizzi Ford HS-CAN (`TODO(verify)` elenco indirizzi).
- Info veicolo: VIN, calibration ID, CVN, nome ECU, protocollo, PID supportati. Diagnostica: richieste/s.
- Tutti i sensori: mostra solo i PID supportati dall'auto, valori formattati per definizione.

### Note
- Il wrapper Gradle risulta aggiornato a 9.7.1 (modifica del 2026-12-10 12:22), incompatibile con AGP 8.5.0:
  la build è stata eseguita con Gradle 8.9.

## 2026-12-10 — Statistiche viaggi e confronto iniettori

### Aggiunto
- **Statistiche** (Altro → Statistiche): periodi Oggi / 7 / 30 giorni; distanza, velocità media, litri, L/100 km,
  costo, tempo totale / in movimento / al minimo; grafico km + L/100 km per giorno (fasce di 3 h per "Oggi");
  lista viaggi; export CSV (`;`, virgola decimale) con share sheet; eliminazione viaggi del periodo.
- Prezzo carburante €/L (DataStore) impostabile da Statistiche o Impostazioni.
- `TripTracker` / `TripAccumulator` / `TripRecorder`: un viaggio = motore acceso → spento; km e litri integrati
  da 01 0D e 01 5E (stima dell'app); checkpoint in Room ogni 30 s; viaggi < 60 s scartati.
- Room v2: tabella `trips` con migrazione 1→2 (nessuna perdita dati).
- **Iniettori**: 4 barre affiancate centrate sullo zero + grafico a 4 linee (120 s), pronte per i DID Ford
  per-cilindro (`category: "injectors"`, `cylinder: 1..4`); finché non sono verificati la sezione mostra
  NotSupported. Stabilità del minimo live (indicatore indiretto), test guidato 60 s con precondizioni.
- Grafici Canvas riutilizzabili (`ui/components/Charts.kt`).
- Test: `TripTrackerTest`, `TripStatisticsTest`, `InjectorBalanceTest`.

### Modificato
- PID 01 5E (consumo) ora a priorità FAST per un'integrazione accurata dei litri.
- `ManufacturerPids`: `loadJson()` espone anche le voci non verificate; i PID iniettori verificati sono FAST.

### Da verificare
- TODO(verify): soglie di stabilità del minimo (dev. std 10/25 giri) scelte dall'app, da tarare sull'auto.
- Accuratezza km/litri rispetto al computer di bordo.

## [Unreleased] — Milestone 1 Scaffold (2026-12-09)

### Aggiunto
- Struttura completa del progetto Android (Kotlin, Compose, Hilt, Room, DataStore)
- Layer transport: `BluetoothSppTransport` con 3 fallback RFCOMM, `FakeTransport` con profilo diesel simulato
- Layer ELM327: `ElmResponseParser` (header, multi-frame ISO-TP, errori), `ElmSession` (mutex, init sequence, retry)
- Layer OBD PID: `Decoders` per tutti i PID modo 01 da §6.2, `StandardPids`, `PidDefinition`
- Valutatore formule JSON (`FormulaEvaluator`) senza eval/reflection
- `PidDiscovery`, `DtcService`, `VehicleInfoService`, `ReadinessDecoder`
- `PollingScheduler` con priorità FAST/MEDIUM/SLOW, sospensione NO_DATA
- `SessionLogger` (CSV long-format, flush asincrono), `LogReplay`
- `RegenDetector` macchina a stati (NORMAL/SUSPECTED/ACTIVE/COMPLETED/INTERRUPTED)
- `OilStatusRepository`, `DilutionRiskEstimator`
- `InjectorBalanceTest`, `InjectorRepository`
- `ObdForegroundService` con notifiche DPF e riconnessione con backoff
- Room: `AppDatabase` con 5 entità e DAO
- DataStore: `AppPreferences` con tutte le chiavi
- Hilt DI: `AppModule`, `BluetoothModule`
- UI completa: 10 schermate (Connect, Dashboard, Sensors, DPF, DTC, Logs, Tools, Oil, Injectors, Settings)
- Asset: `ford_t7ce.json` (15 PID placeholder, tutti `verified:false`), `generic_it.json` (50+ codici DTC in italiano)
- Test: `ElmResponseParserTest`, `DecodersTest`, `FormulaEvaluatorTest`, `DtcDecoderTest`, `RegenDetectorTest`

### Note
- Tutti i DID Ford in `ford_t7ce.json` sono placeholder ("XXXX") da scoprire con il DID Explorer sull'auto reale
- La verifica sull'auto reale (Milestone 1 checklist) è necessaria prima di proseguire con il Milestone 2
