# CLAUDE.md — OBD Scanner Android (focus diesel/DPF)

Questo file descrive il progetto per Claude Code in Android Studio. Leggilo tutto prima di scrivere codice.
Lingua di lavoro: commenti e UI in **italiano**, identificatori di codice in **inglese**.

---

## 1. Obiettivo

App Android nativa che si collega a un adattatore **ELM327 Bluetooth** e:

1. Scopre e legge **tutti i sensori** che l'auto espone via OBD-II (PID standard modo 01) più PID del costruttore configurabili (modo 22).
2. Registra una **time series** su file di log (sessione per sessione), esportabile.
3. Mostra una **dashboard generale** configurabile.
4. Mostra una **dashboard dedicata alla rigenerazione DPF**, con notifiche anche ad app in background.
5. Legge e gestisce i **codici di errore** (DTC), freeze frame e stato dei monitor di prontezza.
6. Include strumenti extra utili (vedi §9).

L'app è **solo lettura**: l'unica scrittura verso la centralina ammessa è la cancellazione DTC (modo 04), dietro conferma esplicita.

---

## 2. Contesto: veicolo e adattatore di riferimento

- **Auto:** Ford Mondeo Mk5 SW, 2.0 TDCi Duratorq, 150 CV (110 kW), codice motore **T7CE**, Euro 6, diesel.
- Post-trattamento: **DPF** + **LNT** (trappola NOx, con cicli DeNOx/DeSOx). Niente AdBlue/SCR attivo (da verificare).
- Protocollo atteso: **ISO 15765-4 CAN 11 bit 500 kbps** (`ATSP6`); centralina motore (PCM) richiesta `7E0`, risposta `7E8`.
- **Adattatore:** clone ELM327 "v2.1" economico, Bluetooth **Classic** (SPP), nome `OBDII`, PIN `1234`. Non supporta BLE.
  - I cloni possono: rispondere lenti, non supportare richieste multi-PID, restituire `NO DATA`/`STOPPED`/`?`/`BUFFER FULL`, perdere la connessione. Il codice deve essere robusto a tutto questo.
- Dati già visti con Car Scanner su quest'auto (utili come valori attesi in test):
  - Supportati PID standard: giri, velocità, carico, temperatura liquido, MAP, MAF, IAT, rail pressure, EGR comandato/errore, livello carburante, tensione modulo, temperatura ambiente, pedale D/E, coppie, EGT banco 1 sensori 1-3, pressione DPF banco 1, consumo (fuel rate), monitor status.
  - Via PID Ford (modo 22, DID **ancora da scoprire**): soot load %, soot mass open/closed loop (g/L), distanza/tempo dall'ultima rigenerazione, tempo medio tra rigenerazioni, rigenerazioni fallite consecutive, distanza da ultimo DeNOx/DeSOx, oil life %, distanza/tempo dall'ultimo cambio olio, soot in oil, odometro PCM.

---

## 3. Stack tecnico

- **Kotlin**, minSdk 26, targetSdk 35 (o l'ultimo stabile).
- **Jetpack Compose** + Material 3, Navigation Compose.
- **Coroutines + Flow** (StateFlow per lo stato UI, SharedFlow per eventi).
- **Hilt** per la dependency injection.
- **Room** per sessioni, storico rigenerazioni, DTC letti, configurazioni dashboard.
- **DataStore (Preferences)** per impostazioni.
- **Vico** (`com.patrykandpatrick.vico`) per i grafici in Compose.
- **kotlinx.serialization** per i file JSON di definizione dei PID.
- Test: JUnit5 o JUnit4, Turbine per i Flow, MockK.

Non introdurre altre librerie senza motivo. Niente librerie OBD di terze parti nel core: il parser lo scriviamo noi, è piccolo e deve essere testabile.

---

## 4. Architettura

Clean-ish a strati, un solo modulo `app` all'inizio con package separati (si può dividere in moduli Gradle dopo):

```
it.ergin.obdscanner
├── transport/        # Bluetooth SPP, transport fittizio per test/emulatore
│   ├── ObdTransport.kt          (interface: connect, write, readUntilPrompt, close)
│   ├── BluetoothSppTransport.kt
│   └── FakeTransport.kt         (risposte scriptate / replay da log)
├── elm/              # protocollo ELM327
│   ├── ElmSession.kt            (init, invio comando, timeout, retry, mutex: un comando alla volta)
│   ├── ElmResponseParser.kt     (pulizia risposta, header, multi-frame ISO-TP, errori)
│   └── ElmErrors.kt
├── obd/              # semantica OBD
│   ├── pid/
│   │   ├── PidDefinition.kt     (id, mode, header, nome, unità, min/max, decoder)
│   │   ├── StandardPids.kt      (tabella modo 01)
│   │   ├── ManufacturerPids.kt  (caricati da assets/pids/*.json)
│   │   └── Decoders.kt          (formule, funzioni pure)
│   ├── PidDiscovery.kt          (01 00/20/40/60/80/A0/C0 → bitmask supportati)
│   ├── DtcService.kt            (modi 03, 07, 0A, 04, 02)
│   ├── VehicleInfoService.kt    (modo 09: VIN, calibration ID, nome ECU)
│   └── ReadinessDecoder.kt      (01 01, 01 41)
├── polling/
│   ├── PollingScheduler.kt      (priorità, frequenze, set di PID attivi)
│   └── LiveDataRepository.kt    (StateFlow<Map<PidId, Reading>>)
├── logging/
│   ├── SessionLogger.kt         (scrittura CSV bufferizzata)
│   └── LogReplay.kt             (rilettura di un log per grafici e FakeTransport)
├── dpf/
│   ├── RegenDetector.kt         (macchina a stati)
│   └── RegenRepository.kt       (storico in Room)
├── oil/
│   ├── OilStatusRepository.kt   (vita olio, km/giorni dal cambio, fuliggine, registro cambi)
│   └── DilutionRiskEstimator.kt (stima qualitativa, funzione pura testabile)
├── injectors/
│   ├── InjectorBalanceTest.kt   (procedura guidata, precondizioni, statistiche)
│   └── InjectorRepository.kt    (storico test)
├── service/
│   └── ObdForegroundService.kt  (connessione + polling + log + notifiche in background)
├── data/             # Room, DataStore
└── ui/
    ├── connect/  dashboard/  dpf/  sensors/  dtc/  logs/  tools/  settings/
    └── components/  (gauge, tile numerico, grafico live)
```

Regole:
- La connessione e il polling vivono nel **foreground service**, non nelle Activity. La UI osserva i Flow esposti dal repository.
- `ElmSession` serializza tutti i comandi con un `Mutex`: l'ELM327 gestisce **un comando alla volta**.
- I decoder sono **funzioni pure** `(ByteArray) -> Double?` (o tipo dedicato), tutte coperte da unit test.

---

## 5. Comunicazione ELM327

### 5.1 Connessione Bluetooth
- `BluetoothDevice.createRfcommSocketToServiceRecord(UUID.fromString("00001101-0000-1000-8000-00805F9B34FB"))`.
- Fallback se fallisce: `createInsecureRfcommSocketToServiceRecord`, poi il metodo riflessivo `createRfcommSocket(1)` (noto workaround per cloni).
- Chiamare `bluetoothAdapter.cancelDiscovery()` prima di connettere.
- Permessi: `BLUETOOTH_CONNECT`, `BLUETOOTH_SCAN` (API 31+), `BLUETOOTH`/`BLUETOOTH_ADMIN` + posizione per API < 31, `POST_NOTIFICATIONS` (API 33+), `FOREGROUND_SERVICE` + `FOREGROUND_SERVICE_CONNECTED_DEVICE`.
- Schermata di selezione: elenco dei dispositivi **già abbinati** (l'abbinamento con PIN si fa da impostazioni Android o con `createBond()`), ricorda l'ultimo usato.

### 5.2 Lettura
- Leggere byte fino al prompt `>`. Timeout configurabile (default 2 s per comandi AT/init, 1 s per PID; `ATZ` fino a 5 s).
- Pulire: rimuovere `\r`, spazi, echo, righe `SEARCHING...`, `BUS INIT...`.
- Risposte di errore da gestire come tipi distinti: `NO DATA`, `?`, `STOPPED`, `UNABLE TO CONNECT`, `CAN ERROR`, `BUS BUSY`, `BUFFER FULL`, `ERROR`, `<DATA ERROR`, timeout.

### 5.3 Sequenza di init
```
ATZ          reset
ATE0         echo off
ATL0         linefeed off
ATS0         spazi off (risposte più corte → più veloci)
ATH1         header on (serve per distinguere più ECU e per i multi-frame)
ATAT1        adaptive timing
ATSP0        protocollo automatico (poi leggere ATDPN; se fallisce provare ATSP6)
0100         primo PID: forza la ricerca del protocollo
ATDPN        salvare il protocollo trovato
ATRV         tensione batteria letta dall'adattatore
```
- Rendere la sequenza configurabile: alcuni cloni non accettano `ATAT1` o `ATS0`. Se un comando risponde `?`, loggarlo e proseguire.

### 5.4 Header e risposte multiple
- Con `ATH1` le risposte CAN hanno header (es. `7E8`). Più ECU possono rispondere allo stesso PID modo 01: raggruppare per header e, per i dati live, preferire `7E8` (PCM).
- Per il modo 22 impostare l'header della centralina target: `ATSH 7E0` (PCM Ford). Prevedere header configurabile per PID.
- Implementare il riassemblaggio **ISO-TP multi-frame** (First Frame `1x`, Consecutive Frame `2x`) per risposte lunghe (VIN, DTC multipli, PID 7A/7C/8B).

### 5.5 Prestazioni
- Un clone tipico gestisce 8–20 richieste/s. Il throughput va misurato e mostrato nella pagina strumenti.
- Richieste multi-PID modo 01 (fino a 6 PID per richiesta su CAN, es. `010C0D05`): **feature flag**, disattivata di default, da testare sull'adattatore reale.

---

## 6. PID

### 6.1 Discovery
All'avvio sessione interrogare `0100`, `0120`, `0140`, `0160`, `0180`, `01A0`, `01C0` (fermarsi quando il bit "PID successivi supportati" è 0) e costruire l'insieme dei PID supportati. Mostrare all'utente **solo i PID supportati**. Cache per VIN.

### 6.2 PID standard modo 01 — tabella iniziale
Le formule seguono SAE J1979 (A, B, C... = byte di dati in ordine). **Verifica ogni formula contro lo standard o la tabella "OBD-II PIDs" di Wikipedia prima di consolidarla, e scrivi un test per ciascuna.** Le righe marcate ⚠ hanno layout multi-byte con bit di supporto: implementarle con attenzione e verificarle sui dati reali.

| PID | Nome | Formula | Unità |
|----|----|----|----|
| 01 | Monitor status da cancellazione DTC | bitfield (MIL, n. DTC, monitor) | – |
| 04 | Carico motore calcolato | A*100/255 | % |
| 05 | Temperatura liquido | A-40 | °C |
| 0B | Pressione assoluta collettore | A | kPa |
| 0C | Giri motore | (256A+B)/4 | rpm |
| 0D | Velocità | A | km/h |
| 0F | Temperatura aria aspirata | A-40 | °C |
| 10 | Flusso massa aria (MAF) | (256A+B)/100 | g/s |
| 11 | Posizione farfalla | A*100/255 | % |
| 1C | Standard OBD | enum | – |
| 1F | Tempo dall'avvio | 256A+B | s |
| 21 | Distanza con MIL accesa | 256A+B | km |
| 23 | Pressione rail (gauge) | 10*(256A+B) | kPa |
| 2C | EGR comandato | A*100/255 | % |
| 2D | Errore EGR | A*100/128-100 | % |
| 2F | Livello carburante | A*100/255 | % |
| 30 | Cicli di riscaldamento da cancellazione | A | – |
| 31 | Distanza da cancellazione DTC | 256A+B | km |
| 33 | Pressione barometrica | A | kPa |
| 41 | Monitor status ciclo corrente | bitfield | – |
| 42 | Tensione modulo di controllo | (256A+B)/1000 | V |
| 46 | Temperatura ambiente | A-40 | °C |
| 49/4A | Posizione pedale D/E | A*100/255 | % |
| 4D/4E | Tempo con MIL / da cancellazione | 256A+B | min |
| 51 | Tipo carburante | enum | – |
| 5A | Posizione relativa pedale | A*100/255 | % |
| 5C | Temperatura olio | A-40 | °C |
| 5E | Consumo carburante | (256A+B)/20 | L/h |
| 61 | Coppia richiesta dal guidatore | A-125 | % |
| 62 | Coppia effettiva | A-125 | % |
| 63 | Coppia di riferimento | 256A+B | Nm |
| 78 ⚠ | EGT banco 1 (sensori 1-4) | per sensore: (256x+y)/10-40 | °C |
| 7A ⚠ | DPF banco 1: Δp, ingresso, uscita | vedi J1979 | kPa |
| 7C ⚠ | Temperatura DPF banco 1 ingresso/uscita | per valore: (256x+y)/10-40 | °C |
| 8B ⚠ | Stato post-trattamento diesel | bit rigenerazione DPF in corso, trigger normalizzato, tempi/distanze medie tra rigenerazioni | vari |

Aggiungere gli altri PID J1979 supportati (turbo, VGT, rail, NOx, ecc.) con la stessa struttura. Un PID supportato ma senza decoder va comunque mostrato come **raw hex**.

### 6.3 PID del costruttore (modo 22)
- Definiti in JSON in `assets/pids/ford_t7ce.json`, caricabili anche dall'utente (import file):
```json
{
  "vehicle": "Ford Mondeo Mk5 2.0 TDCi T7CE",
  "pids": [
    {
      "id": "ford_dpf_soot_pct",
      "name": "DPF carico fuliggine",
      "mode": "22",
      "did": "XXXX",
      "header": "7E0",
      "formula": "((A*256)+B)/100",
      "unit": "%",
      "min": 0, "max": 150,
      "verified": false
    }
  ]
}
```
- `formula` è un'espressione semplice su A, B, C, D... valutata da un piccolo parser interno (operatori `+ - * / ( )`, funzioni `signed16(A,B)`, `bit(A,n)`). Niente `eval` di script.
- Risposta attesa: `62` + DID (2 byte) + dati. Se arriva `7F 22 xx` è una risposta negativa (es. `31` request out of range): mostrare il codice NRC.
- **REGOLA IMPORTANTE: non inventare DID.** Quelli trovati online spesso sono di altri motori Ford (es. 6.7 Powerstroke). Ogni DID nel file ha `verified: false` finché non è confermato sull'auto reale. Il file iniziale contiene solo placeholder commentati: i DID si ricavano con il DID Explorer (§9).

---

## 7. Polling

- Ogni PID ha una **priorità**: `FAST` (giri, velocità, pedale, carico: ogni ciclo), `MEDIUM` (temperature, pressioni, EGR, DPF: ogni 2-3 cicli), `SLOW` (carburante, contatori, modo 22 per manutenzione: ogni 10-30 s).
- Il set attivo è l'**unione** di: PID visibili nella schermata corrente + PID della dashboard DPF quando il monitoraggio rigenerazione è attivo + PID selezionati per il log.
- Se un PID risponde `NO DATA` N volte di seguito, sospenderlo per la sessione.
- Rilevare **motore spento / quadro spento**: giri = 0 per >5 s oppure perdita di risposte → stato `ENGINE_OFF`. Perdita del socket → riconnessione con backoff (1, 2, 5, 10 s, max 30 s).
- Esporre `StateFlow<ConnectionState>`: `Disconnected`, `Connecting`, `Initializing`, `Connected(protocol)`, `Error(reason)`.

---

## 8. Logging time series

- Una **sessione** = dalla connessione alla disconnessione. Metadati in Room (inizio, fine, VIN, protocollo, km a inizio/fine, file).
- File in `context.getExternalFilesDir("logs")`, nome `obd_YYYYMMDD_HHmmss.csv` (gzip opzionale).
- Formato **long** (robusto a frequenze diverse per PID):
```
timestamp_ms,elapsed_ms,pid_id,value,unit,raw_hex
1733760000123,0,01_0C,801.0,rpm,7E8 04 41 0C 0C 84
```
- Prima riga di commento con metadati (`# vehicle=..., protocol=..., app_version=...`).
- Scrittura **bufferizzata** su coroutine con `Dispatchers.IO`, flush ogni 1-2 s e alla chiusura. Non bloccare mai il polling per scrivere.
- Eventi nel log (`pid_id = EVENT`): inizio/fine rigenerazione, DTC trovati, riconnessioni, marker inserito dall'utente (pulsante "segna momento", utile per annotare "qui il minimo oscillava").
- Pagina **Log**: lista sessioni, dimensione, durata; apri → grafici di più PID sovrapposti con asse tempo comune; condividi/esporta via `FileProvider` + share sheet; export opzionale in formato **wide** (una colonna per PID, campionato a 1 s).

---

## 9. Schermate

1. **Connessione:** scelta adattatore, stato, protocollo, tensione `ATRV`, VIN, pulsante connetti/disconnetti, toggle "avvia log automaticamente".
2. **Dashboard generale** (configurabile, griglia di tile): giri, velocità, temperatura liquido, temperatura olio, carico, boost (MAP − baro), pressione rail, EGR comandato vs errore, consumo L/h e L/100 km, tensione batteria, livello carburante. Tile di tipo: numero, gauge, mini-grafico ultimi 60 s. Layout salvato in Room/DataStore. Modalità "auto" con caratteri grandi e schermo sempre acceso (opzionale).
3. **Dashboard rigenerazione DPF** (vedi §10): stato grande e leggibile (`NORMALE` / `RIGENERAZIONE IN CORSO` / `COMPLETATA` / `INTERROTTA`), temperatura DPF ingresso/uscita, Δp DPF, soot % e soot mass (se DID disponibili), distanza e tempo dall'ultima rigenerazione, grafico temperatura DPF ultimi 15 min, storico rigenerazioni (data, durata, km, esito).
4. **Tutti i sensori:** lista di tutti i PID supportati con valore live, ricerca, filtro per categoria, preferiti; tap → grafico live a tutto schermo.
5. **Errori (DTC):**
   - Modo 03 (memorizzati), 07 (pendenti), 0A (permanenti).
   - Decodifica: due bit alti → lettera P/C/B/U, poi cifre; es. `0x0263` → `P0263`.
   - Descrizione da `assets/dtc/generic_it.json` (codici P0xxx generici); codici costruttore mostrati con "descrizione specifica del costruttore non disponibile".
   - Freeze frame (modo 02) per il DTC che l'ha generato.
   - Stato MIL e monitor di prontezza (01 01 da cancellazione, 01 41 ciclo corrente), con spiegazione in italiano di cosa significa "non completato".
   - **Cancella DTC (modo 04):** dialog di conferma che spiega che si azzerano anche i monitor di prontezza (problema alla revisione) e i freeze frame. Mai automatico.
6. **Log:** vedi §8.
7. **Strumenti:**
   - **Terminale ELM:** invio di comandi raw e risposta, cronologia. Blocca i modi di scrittura/attivazione (`04` solo dalla pagina DTC; `2E`, `2F`, `31`, `3B`, `10 02/03`, `27` bloccati).
   - **DID Explorer (modo 22):** scansione di un intervallo di DID su un header scelto, con ritmo configurabile; elenca i DID che rispondono positivamente, mostra i valori nel tempo ed evidenzia quelli che **cambiano** (es. durante una rigenerazione o a motore acceso/spento). Permette di salvare un DID trovato nel JSON dei PID costruttore con nome e formula. È lo strumento principale per ricavare i DID Ford.
   - **Info veicolo:** VIN (09 02), calibration ID (09 04), CVN (09 06), nome ECU (09 0A), protocollo, PID supportati.
   - **Diagnostica adattatore:** versione (`ATI`, `AT@1`), latenza media per comando, richieste/s, errori.
   - **Test minimo:** a motore caldo e al minimo registra 60 s di giri e statistiche (media, deviazione standard, min/max), per documentare le oscillazioni del minimo.
   - **Prestazioni:** cronometro 0-100 km/h e 80-120 km/h basato sul PID velocità (avviso: solo come curiosità).
8. **Olio motore e cambio:** vedi §10-bis.
9. **Iniettori / cilindri:** vedi §10-ter.
10. **Impostazioni:** unità, soglie notifiche, frequenze di polling, sequenza init, multi-PID on/off, header di default per modo 22, import/export JSON PID, tema.

---

## 10. Rilevamento rigenerazione DPF

Macchina a stati in `RegenDetector` con input dai PID disponibili, in ordine di affidabilità:

1. **PID 01 8B** bit "rigenerazione DPF in corso", se supportato.
2. **DID Ford** "distanza dall'ultima rigenerazione" che si azzera, se configurato e verificato.
3. **Temperatura DPF ingresso (01 7C) o EGT (01 78)** sopra soglia (default 450 °C, configurabile) per più di 30 s consecutivi.
4. Supporto: soot % in calo continuo, consumo al minimo anomalo, minimo alzato.

Stati e transizioni:
```
NORMAL → SUSPECTED   (un indicatore secondario scatta)
SUSPECTED → ACTIVE   (indicatore primario confermato o temperatura sopra soglia per 30 s)
ACTIVE → COMPLETED   (flag off / temperatura sotto soglia − isteresi per 60 s / distanza azzerata)
ACTIVE → INTERRUPTED (ENGINE_OFF o disconnessione durante ACTIVE)
COMPLETED/INTERRUPTED → NORMAL
```
Ogni rigenerazione registrata in Room: inizio, fine, durata, km percorsi durante, temperatura massima, soot iniziale/finale se disponibili, esito.

Notifiche (canale dedicato, importanza alta per "in corso"):
- **In corso:** "Rigenerazione DPF in corso: se puoi, non spegnere il motore." (notifica persistente aggiornata con durata).
- **Completata:** durata e km.
- **Interrotta:** "Rigenerazione interrotta: alla prossima occasione fai 15-20 minuti di guida extraurbana."
- **Soot alto** (se DID soot disponibile, soglia configurabile, es. 80%): suggerimento di fare un giro extraurbano.
- Anti-spam: nessuna notifica duplicata entro N minuti.

La notifica non deve mai invitare a interagire col telefono durante la guida: testo informativo, nessuna azione richiesta.

---

## 10-bis. Olio motore e olio cambio

Pagina dedicata "Olio", con due sezioni. Ogni dato è mostrato solo se l'auto lo espone; altrimenti stato `NotSupported` con spiegazione.

### Olio motore
Dati (standard modo 01 + DID Ford PCM `7E0`, da scoprire con il DID Explorer):
- **Vita olio residua %** (Ford "Oil Life %", visto in Car Scanner: 5% al 9/12/2026).
- **Distanza e tempo dall'ultimo cambio olio** (visti: 8.524 km, ~111 giorni).
- **Fuliggine calcolata nell'olio** (Ford "Calculated Soot in Oil", visto: 1.744 mg).
- **Temperatura olio** (01 5C o DID Ford).
- **Pressione olio raw** (Ford "Engine oil pressure raw", visto: 23 kPa a motore acceso al minimo: verificare unità e significato prima di usarlo per avvisi).
- Contatore rigenerazioni DPF e DeNOx/DeSOx dall'ultimo cambio olio (calcolato dallo storico in Room): sono le fasi che diluiscono l'olio con gasolio.

Funzioni:
- Indicatore grande con vita olio % e stima km residui (dalla percorrenza media giornaliera calcolata dai log).
- **Avvisi:** vita olio sotto 20% (promemoria), sotto 10% (cambio consigliato), 0% (scaduto); soglie configurabili.
- **Stima rischio diluizione** (indicatore qualitativo basso/medio/alto, chiaramente etichettato come stima dell'app e non dato della centralina): sale con rigenerazioni interrotte, molti tragitti brevi a motore freddo (temperatura liquido < 70 °C per gran parte della sessione), rigenerazioni frequenti. Suggerisce di controllare il livello con l'astina: se il livello **sale**, c'è gasolio nell'olio.
- **Registro cambi olio** inserito dall'utente (data, km, olio usato e specifica ACEA, officina, note). Quando la centralina azzera "distanza dall'ultimo cambio", proporre di registrare il cambio.
- Grafico storico della vita olio % e della fuliggine nell'olio, ricavato dai log.

### Olio cambio
- Prima **scoprire se esiste una centralina cambio** (TCM): provare richieste con `ATSH 7E1` (risposta `7E9`) e, sui Ford, verificare quali moduli rispondono. Car Scanner mostrava un "Transmission Odometer", quindi è probabile che ci sia un TCM (cambio automatico/Powershift): da verificare.
- Se c'è: temperatura olio cambio, marcia inserita (PID standard 01 A4 se supportato), eventuali contatori di usura/adattamento o distanza dall'ultimo cambio olio cambio **solo se esposti da DID verificati**.
- Se l'auto ha cambio manuale o il TCM non espone nulla: mostrare un promemoria manuale basato sui km (intervallo impostato dall'utente) e il registro interventi.
- Non presentare mai come "dato della centralina" un valore stimato dall'app.

---

## 10-ter. Iniettori: confronto dei 4 cilindri

Obiettivo: vedere **in parallelo i 4 cilindri** e capire se uno lavora diversamente dagli altri (causa tipica di minimo irregolare su diesel common rail).

### Dati
I PID standard OBD **non** espongono dati per cilindro su un diesel (il monitor misfire 01 01 risulta "non disponibile" su quest'auto). Servono DID Ford della PCM (`7E0`), da cercare con il DID Explorer. Grandezze tipiche esposte dalle centraline Ford/Delphi/Bosch, da verificare sull'auto:
- **Correzione quantità / bilanciamento iniettore** per cilindro 1-4 (mg/corsa o %): è il dato principale.
- **Correzione di velocità per cilindro / smooth running / variazione accelerazione albero motore** per cilindro.
- Codici di taratura iniettori (IQA/C2I) memorizzati: solo lettura, utili per confronto con l'etichetta fisica.
- Contesto: giri, temperatura liquido, pressione rail comandata vs reale, quantità iniettata totale, carico.

Nel JSON dei PID costruttore usare `category: "injectors"` e un campo `cylinder: 1..4`, così la UI raggruppa i 4 valori in automatico.

### UI
- **4 barre affiancate o un grafico a barre centrato sullo zero** (valore positivo = la centralina aggiunge gasolio a quel cilindro, negativo = toglie), aggiornate in tempo reale.
- Sotto, **grafico a 4 linee** degli ultimi 60-120 s per vedere se uno oscilla.
- Statistiche per cilindro durante il test: media, min, max, deviazione standard; evidenziare il cilindro che si discosta di più dalla media degli altri.
- Soglie di attenzione **configurabili** e indicate come indicative (default: |correzione| > 3 mg/corsa = attenzione, > 5 = anomala; da adattare dopo aver visto i valori reali dell'auto). Non presentare l'esito come diagnosi certa.

### Procedura di test guidata
1. Controlla le precondizioni e mostra cosa manca: motore acceso, temperatura liquido ≥ 80 °C, velocità 0, nessuna rigenerazione DPF in corso (da `RegenDetector`), possibilmente clima spento.
2. Registra 60 s al minimo (polling prioritario solo sui PID iniettori + giri, per massimizzare la frequenza).
3. Facoltativo: secondo passaggio a 1.500-2.000 giri tenuti costanti per 30 s.
4. Risultato: tabella per cilindro, grafico, testo esplicativo in italiano, salvataggio nello storico con data e km, così si confrontano i test nel tempo.
5. Collegamento con il **Test minimo** (§9): se il minimo oscilla, mostrare in parallelo giri e correzioni iniettori nello stesso grafico.

---

## 11. Foreground service

- `ObdForegroundService` con `foregroundServiceType="connectedDevice"`.
- Avviato dall'utente (pulsante connetti) o dall'opzione "connetti automaticamente": tentativi di connessione periodici quando il telefono si collega a un dispositivo Bluetooth configurato (es. autoradio) via broadcast `ACTION_ACL_CONNECTED`.
- Notifica persistente con stato connessione, stato rigenerazione e azione "Disconnetti".
- Rilascia socket e chiude il log in `onDestroy`.
- Gestire l'ottimizzazione batteria: guida all'utente per escludere l'app (molti Xiaomi/HyperOS la uccidono in background).

---

## 12. Test

- **Unit test** per ogni decoder PID, il parser delle risposte ELM (con e senza header, con spazi, multi-frame, errori), la decodifica DTC, il valutatore di formule JSON e `RegenDetector` (scenari scriptati: rigenerazione completa, interrotta, falsi positivi da picco breve di temperatura).
- **FakeTransport** che risponde da una tabella o da un file di log registrato: l'app deve essere usabile nell'emulatore senza auto. Includere un profilo fittizio "diesel con rigenerazione" che simula la salita e discesa di temperatura DPF.
- Stringhe di risposta reali per i test: inserirle in `src/test/resources/elm/`.

---

## 13. Milestone

1. Transport SPP + `ElmSession` + init + terminale ELM. **Verifica sull'auto reale prima di proseguire.**
2. Discovery PID + decoder modo 01 + pagina "Tutti i sensori".
3. Polling scheduler + foreground service + riconnessione.
4. Logging CSV + pagina Log con grafici e condivisione.
5. Pagina DTC completa (03/07/0A/02/04, monitor).
6. Dashboard generale configurabile.
7. RegenDetector + dashboard DPF + notifiche + storico.
8. DID Explorer + PID costruttore da JSON.
9. Pagina Olio (motore e cambio) + registro cambi + avvisi.
10. Pagina Iniettori con confronto 4 cilindri + test guidato.
11. Strumenti extra (info veicolo, test minimo, prestazioni, diagnostica adattatore).

A ogni milestone: compila, test verdi, breve nota in `CHANGELOG.md`.

---

## 14. Regole per Claude

- Non inventare formule o DID: se non sei sicuro, scrivi un `TODO(verify)` e un test che documenta il dubbio.
- Nessun comando che modifica la centralina oltre al modo 04 con conferma. Niente rigenerazioni forzate, routine o codifiche.
- Codice idiomatico Kotlin, niente `!!`, errori modellati con `sealed class`/`Result`.
- Tutte le operazioni di I/O fuori dal main thread.
- Ogni schermata ha uno stato `Loading` / `Content` / `Error` / `NotSupported` ("la tua auto non espone questo dato").
- Prima di grandi refactoring, proponi il piano e aspetta conferma.
