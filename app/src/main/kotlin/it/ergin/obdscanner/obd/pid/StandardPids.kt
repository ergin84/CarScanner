package it.ergin.obdscanner.obd.pid

object StandardPids {

    val ALL: List<PidDefinition> = listOf(
        PidDefinition(
            id = "01_0C", mode = "01", pid = "0C",
            name = "Giri motore", unit = "rpm",
            minValue = 0.0, maxValue = 8000.0,
            priority = PidPriority.FAST, category = "engine",
            decoder = Decoders.decodeRpm
        ),
        PidDefinition(
            id = "01_0D", mode = "01", pid = "0D",
            name = "Velocità", unit = "km/h",
            minValue = 0.0, maxValue = 260.0,
            priority = PidPriority.FAST, category = "engine",
            decoder = Decoders.decodeSpeed
        ),
        PidDefinition(
            id = "01_04", mode = "01", pid = "04",
            name = "Carico motore", unit = "%",
            minValue = 0.0, maxValue = 100.0,
            priority = PidPriority.FAST, category = "engine",
            decoder = Decoders.decodeEngineLoad
        ),
        PidDefinition(
            id = "01_05", mode = "01", pid = "05",
            name = "Temperatura liquido", unit = "°C",
            minValue = -40.0, maxValue = 215.0,
            priority = PidPriority.MEDIUM, category = "temperature",
            decoder = Decoders.decodeCoolantTemp
        ),
        PidDefinition(
            id = "01_0F", mode = "01", pid = "0F",
            name = "Temperatura aria aspirata", unit = "°C",
            minValue = -40.0, maxValue = 215.0,
            priority = PidPriority.MEDIUM, category = "temperature",
            decoder = Decoders.decodeIntakeTemp
        ),
        PidDefinition(
            id = "01_5C", mode = "01", pid = "5C",
            name = "Temperatura olio", unit = "°C",
            minValue = -40.0, maxValue = 215.0,
            priority = PidPriority.MEDIUM, category = "temperature",
            decoder = Decoders.decodeOilTemp
        ),
        PidDefinition(
            id = "01_0B", mode = "01", pid = "0B",
            name = "Pressione collettore (MAP)", unit = "kPa",
            minValue = 0.0, maxValue = 400.0,
            priority = PidPriority.MEDIUM, category = "pressure",
            decoder = Decoders.decodeMap
        ),
        PidDefinition(
            id = "01_10", mode = "01", pid = "10",
            name = "Flusso massa aria (MAF)", unit = "g/s",
            minValue = 0.0, maxValue = 655.35,
            priority = PidPriority.MEDIUM, category = "engine",
            decoder = Decoders.decodeMaf
        ),
        PidDefinition(
            id = "01_11", mode = "01", pid = "11",
            name = "Posizione farfalla", unit = "%",
            minValue = 0.0, maxValue = 100.0,
            priority = PidPriority.MEDIUM, category = "engine",
            decoder = Decoders.decodeThrottlePos
        ),
        PidDefinition(
            id = "01_23", mode = "01", pid = "23",
            name = "Pressione rail", unit = "kPa",
            minValue = 0.0, maxValue = 655350.0,
            priority = PidPriority.MEDIUM, category = "fuel",
            decoder = Decoders.decodeRailPressure
        ),
        PidDefinition(
            id = "01_2C", mode = "01", pid = "2C",
            name = "EGR comandato", unit = "%",
            minValue = 0.0, maxValue = 100.0,
            priority = PidPriority.MEDIUM, category = "engine",
            decoder = Decoders.decodeEgrCommanded
        ),
        PidDefinition(
            id = "01_2D", mode = "01", pid = "2D",
            name = "Errore EGR", unit = "%",
            minValue = -100.0, maxValue = 99.2,
            priority = PidPriority.MEDIUM, category = "engine",
            decoder = Decoders.decodeEgrError
        ),
        PidDefinition(
            id = "01_2F", mode = "01", pid = "2F",
            name = "Livello carburante", unit = "%",
            minValue = 0.0, maxValue = 100.0,
            priority = PidPriority.SLOW, category = "fuel",
            decoder = Decoders.decodeFuelLevel
        ),
        PidDefinition(
            id = "01_33", mode = "01", pid = "33",
            name = "Pressione barometrica", unit = "kPa",
            minValue = 0.0, maxValue = 255.0,
            priority = PidPriority.SLOW, category = "pressure",
            decoder = Decoders.decodeBaroPressure
        ),
        PidDefinition(
            id = "01_42", mode = "01", pid = "42",
            name = "Tensione modulo", unit = "V",
            minValue = 0.0, maxValue = 65.535,
            priority = PidPriority.MEDIUM, category = "electrical",
            decoder = Decoders.decodeModuleVoltage
        ),
        PidDefinition(
            id = "01_46", mode = "01", pid = "46",
            name = "Temperatura ambiente", unit = "°C",
            minValue = -40.0, maxValue = 215.0,
            priority = PidPriority.SLOW, category = "temperature",
            decoder = Decoders.decodeAmbientTemp
        ),
        PidDefinition(
            id = "01_49", mode = "01", pid = "49",
            name = "Posizione pedale D", unit = "%",
            minValue = 0.0, maxValue = 100.0,
            priority = PidPriority.FAST, category = "engine",
            decoder = Decoders.decodePedalD
        ),
        PidDefinition(
            id = "01_4A", mode = "01", pid = "4A",
            name = "Posizione pedale E", unit = "%",
            minValue = 0.0, maxValue = 100.0,
            priority = PidPriority.FAST, category = "engine",
            decoder = Decoders.decodePedalE
        ),
        PidDefinition(
            id = "01_5A", mode = "01", pid = "5A",
            name = "Posizione relativa pedale", unit = "%",
            minValue = 0.0, maxValue = 100.0,
            priority = PidPriority.FAST, category = "engine",
            decoder = Decoders.decodeRelativePedal
        ),
        PidDefinition(
            id = "01_61", mode = "01", pid = "61",
            name = "Coppia richiesta guidatore", unit = "%",
            minValue = -125.0, maxValue = 130.0,
            priority = PidPriority.MEDIUM, category = "engine",
            decoder = Decoders.decodeTorqueDriver
        ),
        PidDefinition(
            id = "01_62", mode = "01", pid = "62",
            name = "Coppia effettiva", unit = "%",
            minValue = -125.0, maxValue = 130.0,
            priority = PidPriority.MEDIUM, category = "engine",
            decoder = Decoders.decodeTorqueEffective
        ),
        PidDefinition(
            id = "01_63", mode = "01", pid = "63",
            name = "Coppia di riferimento", unit = "Nm",
            minValue = 0.0, maxValue = 65535.0,
            priority = PidPriority.SLOW, category = "engine",
            decoder = Decoders.decodeTorqueReference
        ),
        PidDefinition(
            id = "01_5E", mode = "01", pid = "5E",
            name = "Consumo carburante", unit = "L/h",
            minValue = 0.0, maxValue = 3276.75,
            priority = PidPriority.FAST, category = "fuel",
            decoder = Decoders.decodeFuelRate
        ),
        PidDefinition(
            id = "01_1F", mode = "01", pid = "1F",
            name = "Tempo dall'avvio", unit = "s",
            minValue = 0.0, maxValue = 65535.0,
            priority = PidPriority.SLOW, category = "general",
            decoder = Decoders.decodeRuntime
        ),
        PidDefinition(
            id = "01_21", mode = "01", pid = "21",
            name = "Distanza con MIL accesa", unit = "km",
            minValue = 0.0, maxValue = 65535.0,
            priority = PidPriority.SLOW, category = "general",
            decoder = Decoders.decodeDistanceMil
        ),
        PidDefinition(
            id = "01_31", mode = "01", pid = "31",
            name = "Distanza da cancellazione DTC", unit = "km",
            minValue = 0.0, maxValue = 65535.0,
            priority = PidPriority.SLOW, category = "general",
            decoder = Decoders.decodeDistanceSinceCleared
        ),
        PidDefinition(
            id = "01_30", mode = "01", pid = "30",
            name = "Cicli riscaldamento da cancellazione", unit = "",
            minValue = 0.0, maxValue = 255.0,
            priority = PidPriority.SLOW, category = "general",
            decoder = Decoders.decodeWarmupsSinceCleared
        ),
        PidDefinition(
            id = "01_78", mode = "01", pid = "78",
            name = "EGT banco 1 sensore 1", unit = "°C",
            minValue = -40.0, maxValue = 6513.5,
            priority = PidPriority.MEDIUM, category = "temperature",
            decoder = Decoders.decodeEgt78First
        ),
        PidDefinition(
            id = "01_7A", mode = "01", pid = "7A",
            name = "DPF Δp banco 1", unit = "kPa",
            minValue = 0.0, maxValue = 327.65,
            priority = PidPriority.MEDIUM, category = "dpf",
            decoder = Decoders.decodeDpf7ADelta
        ),
        PidDefinition(
            id = "01_7C", mode = "01", pid = "7C",
            name = "Temp. DPF ingresso", unit = "°C",
            minValue = -40.0, maxValue = 6513.5,
            priority = PidPriority.MEDIUM, category = "dpf",
            decoder = Decoders.decodeDpf7CInlet
        ),
        PidDefinition(
            id = "01_7C_out", mode = "01", pid = "7C",
            name = "Temp. DPF uscita", unit = "°C",
            minValue = -40.0, maxValue = 6513.5,
            priority = PidPriority.MEDIUM, category = "dpf",
            decoder = Decoders.decodeDpf7COutlet
        ),
        PidDefinition(
            id = "01_8B", mode = "01", pid = "8B",
            name = "Stato post-trattamento", unit = "",
            minValue = 0.0, maxValue = 1.0,
            priority = PidPriority.FAST, category = "dpf",
            decoder = Decoders.decodeRegenActive
        ),
    ) + extended()

    // Getter e non val: ALL (sopra) viene inizializzato prima delle proprietà dichiarate dopo.

    /** Standard OBD dichiarato dalla centralina (PID 1C), SAE J1979. */
    private val OBD_STANDARDS: Map<Int, String> get() = mapOf(
        1 to "OBD-II (CARB)", 2 to "OBD (EPA)", 3 to "OBD e OBD-II", 4 to "OBD-I",
        5 to "Non conforme OBD", 6 to "EOBD (Europa)", 7 to "EOBD e OBD-II", 8 to "EOBD e OBD",
        9 to "EOBD, OBD e OBD-II", 10 to "JOBD", 11 to "JOBD e OBD-II", 12 to "JOBD e EOBD",
        13 to "JOBD, EOBD e OBD-II",
    )

    /** Tipo di carburante (PID 51), SAE J1979. */
    private val FUEL_TYPES: Map<Int, String> get() = mapOf(
        0 to "Non disponibile", 1 to "Benzina", 2 to "Metanolo", 3 to "Etanolo", 4 to "Diesel",
        5 to "GPL", 6 to "Metano (CNG)", 7 to "Propano", 8 to "Elettrico", 19 to "Ibrido diesel",
        23 to "Bifuel diesel",
    )

    private fun def(
        id: String, pid: String, name: String, unit: String,
        min: Double, max: Double, priority: PidPriority, category: String,
        decoder: (ByteArray) -> Double?, decimals: Int = 1, labels: Map<Int, String>? = null,
    ) = PidDefinition(
        id = id, mode = "01", pid = pid, name = name, unit = unit,
        minValue = min, maxValue = max, priority = priority, category = category,
        valueLabels = labels, decimals = decimals, decoder = decoder,
    )

    /**
     * PID J1979 supportati dal Mondeo T7CE che prima erano mostrati solo come hex.
     * Definizioni con lo stesso PID condividono una sola richiesta per ciclo (vedi PollingScheduler).
     */
    private fun extended(): List<PidDefinition> = listOf(
        def("01_13", "13", "Sonde O2 presenti", "", 0.0, 8.0, PidPriority.SLOW, "general", Decoders.decodeO2SensorsPresent, decimals = 0),
        def("01_1C", "1C", "Standard OBD", "", 0.0, 255.0, PidPriority.SLOW, "general", Decoders.decodeEnum, labels = OBD_STANDARDS),
        def("01_24_lambda", "24", "Sonda O2 1 lambda", "λ", 0.0, 2.0, PidPriority.MEDIUM, "engine", Decoders.decodeO2Lambda24, decimals = 3),
        def("01_24_volt", "24", "Sonda O2 1 tensione", "V", 0.0, 8.0, PidPriority.MEDIUM, "engine", Decoders.decodeO2Voltage24, decimals = 3),
        def("01_3C", "3C", "Temp. catalizzatore B1 S1", "°C", -40.0, 1000.0, PidPriority.MEDIUM, "temperature", Decoders.decodeCatalystTemp),
        def("01_3E", "3E", "Temp. catalizzatore B1 S2", "°C", -40.0, 1000.0, PidPriority.MEDIUM, "temperature", Decoders.decodeCatalystTemp),
        def("01_45", "45", "Posizione relativa farfalla", "%", 0.0, 100.0, PidPriority.MEDIUM, "engine", Decoders.decodePercentA),
        def("01_4C", "4C", "Attuatore farfalla comandato", "%", 0.0, 100.0, PidPriority.MEDIUM, "engine", Decoders.decodePercentA),
        def("01_4D", "4D", "Tempo con MIL accesa", "min", 0.0, 65535.0, PidPriority.SLOW, "general", Decoders.decodeMinutes, decimals = 0),
        def("01_4E", "4E", "Tempo da cancellazione DTC", "min", 0.0, 65535.0, PidPriority.SLOW, "general", Decoders.decodeMinutes, decimals = 0),
        def("01_51", "51", "Tipo carburante", "", 0.0, 255.0, PidPriority.SLOW, "fuel", Decoders.decodeEnum, labels = FUEL_TYPES),
        def("01_5D", "5D", "Anticipo iniezione", "°", -210.0, 302.0, PidPriority.MEDIUM, "fuel", Decoders.decodeInjectionTiming),
        def("01_64_idle", "64", "Coppia % al minimo", "%", -125.0, 130.0, PidPriority.SLOW, "engine", Decoders.decodeTorquePoint64(0), decimals = 0),
        def("01_64_p1", "64", "Coppia % punto motore 1", "%", -125.0, 130.0, PidPriority.SLOW, "engine", Decoders.decodeTorquePoint64(1), decimals = 0),
        def("01_64_p2", "64", "Coppia % punto motore 2", "%", -125.0, 130.0, PidPriority.SLOW, "engine", Decoders.decodeTorquePoint64(2), decimals = 0),
        def("01_64_p3", "64", "Coppia % punto motore 3", "%", -125.0, 130.0, PidPriority.SLOW, "engine", Decoders.decodeTorquePoint64(3), decimals = 0),
        def("01_64_p4", "64", "Coppia % punto motore 4", "%", -125.0, 130.0, PidPriority.SLOW, "engine", Decoders.decodeTorquePoint64(4), decimals = 0),
        def("01_66", "66", "MAF sensore A", "g/s", 0.0, 2048.0, PidPriority.MEDIUM, "engine", Decoders.decodeMaf66A, decimals = 2),
        def("01_67", "67", "Temp. liquido sensore 1", "°C", -40.0, 215.0, PidPriority.MEDIUM, "temperature", Decoders.decodeCoolant67S1, decimals = 0),
        def("01_68", "68", "Temp. aria aspirata B1 S1", "°C", -40.0, 215.0, PidPriority.MEDIUM, "temperature", Decoders.decodeIat68S1, decimals = 0),
        def("01_69_cmd", "69", "EGR comandato (69)", "%", 0.0, 100.0, PidPriority.MEDIUM, "engine", Decoders.decodeEgr69Commanded),
        def("01_69_act", "69", "EGR effettivo (69)", "%", 0.0, 100.0, PidPriority.MEDIUM, "engine", Decoders.decodeEgr69Actual),
        def("01_69_err", "69", "Errore EGR (69)", "%", -100.0, 100.0, PidPriority.MEDIUM, "engine", Decoders.decodeEgr69Error),
        def("01_6A_cmd", "6A", "Flusso aria aspirata comandato", "%", 0.0, 100.0, PidPriority.MEDIUM, "engine", Decoders.decodeIntakeFlow6ACommanded),
        def("01_6A_pos", "6A", "Posizione flusso aria aspirata", "%", 0.0, 100.0, PidPriority.MEDIUM, "engine", Decoders.decodeIntakeFlow6APosition),
        def("01_6D_cmd", "6D", "Pressione rail comandata", "MPa", 0.0, 250.0, PidPriority.MEDIUM, "fuel", Decoders.decodeRail6DCommanded),
        def("01_6D_act", "6D", "Pressione rail effettiva", "MPa", 0.0, 250.0, PidPriority.MEDIUM, "fuel", Decoders.decodeRail6DActual),
        def("01_6D_temp", "6D", "Temperatura rail", "°C", -40.0, 215.0, PidPriority.MEDIUM, "fuel", Decoders.decodeRail6DTemp, decimals = 0),
        def("01_70_cmd", "70", "Pressione turbo comandata (ass.)", "kPa", 0.0, 400.0, PidPriority.FAST, "pressure", Decoders.decodeBoost70Commanded),
        def("01_70_act", "70", "Pressione turbo effettiva (ass.)", "kPa", 0.0, 400.0, PidPriority.FAST, "pressure", Decoders.decodeBoost70Actual),
        def("01_71_cmd", "71", "Turbina VGT comandata", "%", 0.0, 100.0, PidPriority.MEDIUM, "pressure", Decoders.decodeVgt71Commanded),
        def("01_71_act", "71", "Turbina VGT effettiva", "%", 0.0, 100.0, PidPriority.MEDIUM, "pressure", Decoders.decodeVgt71Actual),
        def("01_77", "77", "Temp. aria dopo intercooler", "°C", -40.0, 215.0, PidPriority.MEDIUM, "temperature", Decoders.decodeChargeAir77, decimals = 0),
        def("01_78_s2", "78", "EGT banco 1 sensore 2", "°C", -40.0, 1200.0, PidPriority.MEDIUM, "temperature", Decoders.decodeEgt78Sensor(1)),
        def("01_78_s3", "78", "EGT banco 1 sensore 3", "°C", -40.0, 1200.0, PidPriority.MEDIUM, "temperature", Decoders.decodeEgt78Sensor(2)),
        def("01_78_s4", "78", "EGT banco 1 sensore 4", "°C", -40.0, 1200.0, PidPriority.MEDIUM, "temperature", Decoders.decodeEgt78Sensor(3)),
        def("01_7A_in", "7A", "DPF pressione ingresso", "kPa", 0.0, 655.35, PidPriority.MEDIUM, "dpf", Decoders.decodeDpf7AInlet, decimals = 2),
        def("01_7A_out", "7A", "DPF pressione uscita", "kPa", 0.0, 655.35, PidPriority.MEDIUM, "dpf", Decoders.decodeDpf7AOutlet, decimals = 2),
        def("01_7F_total", "7F", "Ore motore totali", "h", 0.0, 1.0e6, PidPriority.SLOW, "general", Decoders.decodeRunTimeTotal7F),
        def("01_7F_idle", "7F", "Ore motore al minimo", "h", 0.0, 1.0e6, PidPriority.SLOW, "general", Decoders.decodeRunTimeIdle7F),
        def("01_87", "87", "MAP sensore A (87)", "kPa", 0.0, 2048.0, PidPriority.MEDIUM, "pressure", Decoders.decodeMap87A, decimals = 2),
        def("01_8E", "8E", "Coppia di attrito motore", "%", -125.0, 130.0, PidPriority.SLOW, "engine", Decoders.decodeFrictionTorque, decimals = 0),
    )

    val byPid: Map<String, List<PidDefinition>> by lazy {
        ALL.groupBy { it.pid.uppercase() }
    }

    val byId: Map<String, PidDefinition> by lazy {
        ALL.associateBy { it.id }
    }
}
