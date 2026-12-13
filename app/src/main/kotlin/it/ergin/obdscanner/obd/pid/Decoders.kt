package it.ergin.obdscanner.obd.pid

import it.ergin.obdscanner.obd.AftertreatmentStatus
import it.ergin.obdscanner.obd.DpfPressureData

/**
 * All PID decoder functions are pure: (ByteArray) -> Double?
 * Byte array contains the data bytes AFTER the mode/PID response bytes.
 * e.g., for "7E8 04 41 0C 0C 84", dataBytes = [0C, 84]
 *
 * Formulas from SAE J1979 / CLAUDE.md §6.2. Each is verified against the standard.
 */
object Decoders {

    private fun ByteArray.u(i: Int): Int = this.getOrNull(i)?.toInt()?.and(0xFF) ?: 0

    // --- Engine ---

    /** PID 0C: (256A+B)/4 → rpm */
    val decodeRpm: (ByteArray) -> Double? = { bytes ->
        if (bytes.size >= 2) (256 * bytes.u(0) + bytes.u(1)) / 4.0 else null
    }

    /** PID 0D: A → km/h */
    val decodeSpeed: (ByteArray) -> Double? = { bytes ->
        if (bytes.isNotEmpty()) bytes.u(0).toDouble() else null
    }

    /** PID 04: A*100/255 → % */
    val decodeEngineLoad: (ByteArray) -> Double? = { bytes ->
        if (bytes.isNotEmpty()) bytes.u(0) * 100.0 / 255.0 else null
    }

    /** PID 05: A-40 → °C */
    val decodeCoolantTemp: (ByteArray) -> Double? = { bytes ->
        if (bytes.isNotEmpty()) bytes.u(0) - 40.0 else null
    }

    /** PID 0F: A-40 → °C */
    val decodeIntakeTemp: (ByteArray) -> Double? = { bytes ->
        if (bytes.isNotEmpty()) bytes.u(0) - 40.0 else null
    }

    /** PID 5C: A-40 → °C */
    val decodeOilTemp: (ByteArray) -> Double? = { bytes ->
        if (bytes.isNotEmpty()) bytes.u(0) - 40.0 else null
    }

    /** PID 0B: A → kPa */
    val decodeMap: (ByteArray) -> Double? = { bytes ->
        if (bytes.isNotEmpty()) bytes.u(0).toDouble() else null
    }

    /** PID 10: (256A+B)/100 → g/s */
    val decodeMaf: (ByteArray) -> Double? = { bytes ->
        if (bytes.size >= 2) (256 * bytes.u(0) + bytes.u(1)) / 100.0 else null
    }

    /** PID 11: A*100/255 → % */
    val decodeThrottlePos: (ByteArray) -> Double? = { bytes ->
        if (bytes.isNotEmpty()) bytes.u(0) * 100.0 / 255.0 else null
    }

    /** PID 23: 10*(256A+B) → kPa */
    val decodeRailPressure: (ByteArray) -> Double? = { bytes ->
        if (bytes.size >= 2) 10.0 * (256 * bytes.u(0) + bytes.u(1)) else null
    }

    /** PID 2C: A*100/255 → % */
    val decodeEgrCommanded: (ByteArray) -> Double? = { bytes ->
        if (bytes.isNotEmpty()) bytes.u(0) * 100.0 / 255.0 else null
    }

    /** PID 2D: A*100/128-100 → % */
    val decodeEgrError: (ByteArray) -> Double? = { bytes ->
        if (bytes.isNotEmpty()) bytes.u(0) * 100.0 / 128.0 - 100.0 else null
    }

    /** PID 2F: A*100/255 → % */
    val decodeFuelLevel: (ByteArray) -> Double? = { bytes ->
        if (bytes.isNotEmpty()) bytes.u(0) * 100.0 / 255.0 else null
    }

    /** PID 33: A → kPa */
    val decodeBaroPressure: (ByteArray) -> Double? = { bytes ->
        if (bytes.isNotEmpty()) bytes.u(0).toDouble() else null
    }

    /** PID 42: (256A+B)/1000 → V */
    val decodeModuleVoltage: (ByteArray) -> Double? = { bytes ->
        if (bytes.size >= 2) (256 * bytes.u(0) + bytes.u(1)) / 1000.0 else null
    }

    /** PID 46: A-40 → °C */
    val decodeAmbientTemp: (ByteArray) -> Double? = { bytes ->
        if (bytes.isNotEmpty()) bytes.u(0) - 40.0 else null
    }

    /** PID 49 or 4A: A*100/255 → % */
    val decodePedalD: (ByteArray) -> Double? = { bytes ->
        if (bytes.isNotEmpty()) bytes.u(0) * 100.0 / 255.0 else null
    }

    val decodePedalE: (ByteArray) -> Double? = decodePedalD

    /** PID 61: A-125 → % */
    val decodeTorqueDriver: (ByteArray) -> Double? = { bytes ->
        if (bytes.isNotEmpty()) bytes.u(0) - 125.0 else null
    }

    /** PID 62: A-125 → % */
    val decodeTorqueEffective: (ByteArray) -> Double? = { bytes ->
        if (bytes.isNotEmpty()) bytes.u(0) - 125.0 else null
    }

    /** PID 63: 256A+B → Nm */
    val decodeTorqueReference: (ByteArray) -> Double? = { bytes ->
        if (bytes.size >= 2) (256 * bytes.u(0) + bytes.u(1)).toDouble() else null
    }

    /** PID 5E: (256A+B)/20 → L/h */
    val decodeFuelRate: (ByteArray) -> Double? = { bytes ->
        if (bytes.size >= 2) (256 * bytes.u(0) + bytes.u(1)) / 20.0 else null
    }

    /** PID 1F: 256A+B → s */
    val decodeRuntime: (ByteArray) -> Double? = { bytes ->
        if (bytes.size >= 2) (256 * bytes.u(0) + bytes.u(1)).toDouble() else null
    }

    /** PID 21: 256A+B → km */
    val decodeDistanceMil: (ByteArray) -> Double? = { bytes ->
        if (bytes.size >= 2) (256 * bytes.u(0) + bytes.u(1)).toDouble() else null
    }

    /** PID 31: 256A+B → km */
    val decodeDistanceSinceCleared: (ByteArray) -> Double? = { bytes ->
        if (bytes.size >= 2) (256 * bytes.u(0) + bytes.u(1)).toDouble() else null
    }

    /** PID 30: A → count */
    val decodeWarmupsSinceCleared: (ByteArray) -> Double? = { bytes ->
        if (bytes.isNotEmpty()) bytes.u(0).toDouble() else null
    }

    /** PID 5A: A*100/255 → % */
    val decodeRelativePedal: (ByteArray) -> Double? = { bytes ->
        if (bytes.isNotEmpty()) bytes.u(0) * 100.0 / 255.0 else null
    }

    // --- Complex multi-value decoders ---

    /**
     * Valore a 2 byte in posizione fissa [offset], [offset+1] se il bit [bit] del byte di
     * supporto è attivo. Layout J1979 dei PID multi-sensore (78, 7A, 7C): byte A = bit di
     * supporto con **bit0 = primo valore**, poi i valori a posizione fissa (anche se non supportati).
     */
    private fun supportedWord(bytes: ByteArray, bit: Int, offset: Int): Int? {
        if (bytes.isEmpty() || bytes.u(0) and (1 shl bit) == 0) return null
        if (offset + 1 >= bytes.size) return null
        return 256 * bytes.u(offset) + bytes.u(offset + 1)
    }

    /**
     * PID 78 ⚠: EGT banco 1, sensori 1-4: (256x+y)/10-40 °C.
     * Verificato sul Mondeo T7CE (2026-12-10): supporto `07` = sensori 1-3, risposta multi-frame
     * `41 78 07 0866 096F 0947 0000` → 175,0 / 201,5 / 197,5 °C.
     * TODO(verify): posizione fisica dei sensori (pre-turbo / pre-DOC / pre-DPF) sul T7CE.
     * @return 4 valori, null per i sensori non supportati.
     */
    fun decodeEgt78(bytes: ByteArray): List<Double?> =
        (0 until 4).map { i -> supportedWord(bytes, i, 1 + 2 * i)?.let { it / 10.0 - 40.0 } }

    /** PID 78: primo sensore EGT supportato, come decoder a valore singolo. */
    val decodeEgt78First: (ByteArray) -> Double? = { bytes ->
        decodeEgt78(bytes).firstOrNull { it != null }
    }

    /**
     * PID 7A ⚠: DPF banco 1. A = supporto (bit0 Δp, bit1 pressione ingresso, bit2 uscita);
     * B-C Δp con segno /100 kPa; D-E ingresso, F-G uscita senza segno /100 kPa.
     * Sul Mondeo (2026-12-10): supporto `03`, Δp da −0,60 (minimo, offset sensore) a 8,00 kPa in accelerazione.
     */
    fun decodeDpf7A(bytes: ByteArray): DpfPressureData? {
        if (bytes.size < 3) return null
        val delta = supportedWord(bytes, 0, 1)?.let { raw ->
            (if (raw > 0x7FFF) raw - 0x10000 else raw) / 100.0
        }
        val inlet = supportedWord(bytes, 1, 3)?.let { it / 100.0 }
        val outlet = supportedWord(bytes, 2, 5)?.let { it / 100.0 }
        if (delta == null && inlet == null && outlet == null) return null
        return DpfPressureData(deltaKpa = delta, inletKpa = inlet, outletKpa = outlet)
    }

    val decodeDpf7ADelta: (ByteArray) -> Double? = { bytes ->
        decodeDpf7A(bytes)?.deltaKpa
    }

    /**
     * PID 7C ⚠: temperature DPF banco 1. A = supporto (bit0 ingresso, bit1 uscita),
     * B-C ingresso, D-E uscita: (256x+y)/10-40 °C.
     * TODO(verify): non supportato dal Mondeo T7CE, layout preso da J1979 per analogia con 78/7A.
     */
    fun decodeDpf7C(bytes: ByteArray): List<Double?> =
        (0 until 2).map { i -> supportedWord(bytes, i, 1 + 2 * i)?.let { it / 10.0 - 40.0 } }

    val decodeDpf7CInlet: (ByteArray) -> Double? = { bytes -> decodeDpf7C(bytes).getOrNull(0) }

    val decodeDpf7COutlet: (ByteArray) -> Double? = { bytes -> decodeDpf7C(bytes).getOrNull(1) }

    /**
     * PID 8B ⚠: Diesel aftertreatment status.
     * Bit 0 of byte 0: DPF regen active
     * Bytes 1-2: average distance between regens (km)
     * Bytes 3-4: average time between regens (minutes)
     */
    fun decodeAftertreatment8B(bytes: ByteArray): AftertreatmentStatus {
        val regenActive = if (bytes.isNotEmpty()) bytes.u(0) and 0x01 != 0 else false
        val avgDist = if (bytes.size >= 3) 256 * bytes.u(1) + bytes.u(2) else null
        val avgTime = if (bytes.size >= 5) 256 * bytes.u(3) + bytes.u(4) else null
        return AftertreatmentStatus(
            regenActive = regenActive,
            averageDistanceBetweenRegens = if (avgDist != 0) avgDist else null,
            averageTimeBetweenRegens = if (avgTime != 0) avgTime else null,
        )
    }

    val decodeRegenActive: (ByteArray) -> Double? = { bytes ->
        if (decodeAftertreatment8B(bytes).regenActive) 1.0 else 0.0
    }

    // --- PID J1979 aggiuntivi supportati dal Mondeo T7CE (lista del 2026-12-10) ---
    // I valori di esempio nei commenti sono risposte reali registrate sull'auto.

    private fun word(bytes: ByteArray, offset: Int): Int? =
        if (offset + 1 < bytes.size) 256 * bytes.u(offset) + bytes.u(offset + 1) else null

    private fun supportedByte(bytes: ByteArray, bit: Int, offset: Int): Int? {
        if (bytes.isEmpty() || bytes.u(0) and (1 shl bit) == 0) return null
        return if (offset < bytes.size) bytes.u(offset) else null
    }

    private fun supportedDword(bytes: ByteArray, bit: Int, offset: Int): Long? {
        if (bytes.isEmpty() || bytes.u(0) and (1 shl bit) == 0) return null
        if (offset + 3 >= bytes.size) return null
        return (0 until 4).fold(0L) { acc, i -> (acc shl 8) or bytes.u(offset + i).toLong() }
    }

    /** PID 13: sonde O2 presenti (bitmask banco 1 bit0-3, banco 2 bit4-7) → numero di sonde. Reale: `03` → 2. */
    val decodeO2SensorsPresent: (ByteArray) -> Double? = { bytes ->
        if (bytes.isNotEmpty()) Integer.bitCount(bytes.u(0)).toDouble() else null
    }

    /** PID 1C / 51: valore enumerato A (etichette in [StandardPids]). Reale: 1C `06` = EOBD, 51 `04` = Diesel. */
    val decodeEnum: (ByteArray) -> Double? = { bytes ->
        if (bytes.isNotEmpty()) bytes.u(0).toDouble() else null
    }

    /**
     * PID 24: sonda O2 1 a banda larga. AB → λ = 2/65536·(256A+B); CD → V = 8/65536·(256C+D).
     * Reale: `FFFF0000` → λ ≈ 2,0 (fondo scala: tipico di un diesel con miscela magra), 0 V.
     */
    val decodeO2Lambda24: (ByteArray) -> Double? = { bytes -> word(bytes, 0)?.let { it * 2.0 / 65536.0 } }
    val decodeO2Voltage24: (ByteArray) -> Double? = { bytes -> word(bytes, 2)?.let { it * 8.0 / 65536.0 } }

    /** PID 3C/3E: temperatura catalizzatore (256A+B)/10-40 °C. Reale: `0578` → 100,0 °C. */
    val decodeCatalystTemp: (ByteArray) -> Double? = { bytes -> word(bytes, 0)?.let { it / 10.0 - 40.0 } }

    /** PID 45 / 4C: A·100/255 %. */
    val decodePercentA: (ByteArray) -> Double? = { bytes ->
        if (bytes.isNotEmpty()) bytes.u(0) * 100.0 / 255.0 else null
    }

    /** PID 4D / 4E: 256A+B minuti. */
    val decodeMinutes: (ByteArray) -> Double? = { bytes -> word(bytes, 0)?.toDouble() }

    /** PID 5D: anticipo iniezione (256A+B)/128-210 °. Reale: `668C` → -5,1 °. */
    val decodeInjectionTiming: (ByteArray) -> Double? = { bytes -> word(bytes, 0)?.let { it / 128.0 - 210.0 } }

    /**
     * PID 64: coppia percentuale motore. A = al minimo, B-E = punti motore 1-4, ciascuno x-125 %.
     * Reale: `B6E0C0D6E0` → 57 / 99 / 67 / 89 / 99 % (Car Scanner mostra gli stessi valori).
     */
    fun decodeTorquePoint64(index: Int): (ByteArray) -> Double? = { bytes ->
        if (index < bytes.size) bytes.u(index) - 125.0 else null
    }

    /** PID 66: MAF sensore A (256B+C)/32 g/s, supporto bit0. Reale: `0100ED0000` → 7,41 g/s. */
    val decodeMaf66A: (ByteArray) -> Double? = { bytes -> supportedWord(bytes, 0, 1)?.let { it / 32.0 } }

    /** PID 67: temperatura liquido sensore 1 (B-40), supporto bit0. Reale: `016000` → 56 °C. */
    val decodeCoolant67S1: (ByteArray) -> Double? = { bytes -> supportedByte(bytes, 0, 1)?.let { it - 40.0 } }

    /** PID 68: temperatura aria aspirata banco 1 sensore 1 (B-40), supporto bit0. Reale: `0149…` → 33 °C. */
    val decodeIat68S1: (ByteArray) -> Double? = { bytes -> supportedByte(bytes, 0, 1)?.let { it - 40.0 } }

    /**
     * PID 69: EGR comandato / effettivo / errore (A = supporto: bit0 comandato, bit1 effettivo, bit2 errore).
     * B = comandato B·100/255 %, C = effettivo C·100/255 %, D = errore D·100/128-100 %.
     * Reale in marcia: `075F5E7F` → 37,3 / 36,9 / -0,8 % (coerenti).
     * TODO(verify): al minimo l'auto risponde `0700FEFF` (comandato 0 %, effettivo 99,6 %),
     * Car Scanner mostra invece 0,78: capire se "effettivo" va letto in altro modo a valvola chiusa.
     */
    val decodeEgr69Commanded: (ByteArray) -> Double? = { bytes -> supportedByte(bytes, 0, 1)?.let { it * 100.0 / 255.0 } }
    val decodeEgr69Actual: (ByteArray) -> Double? = { bytes -> supportedByte(bytes, 1, 2)?.let { it * 100.0 / 255.0 } }
    val decodeEgr69Error: (ByteArray) -> Double? = { bytes -> supportedByte(bytes, 2, 3)?.let { it * 100.0 / 128.0 - 100.0 } }

    /**
     * PID 6A: flusso aria aspirata diesel A. B = comandato B·100/255 %, C = posizione relativa C·100/255 %.
     * Reale: `03FFFF0000` → 100 / 100 % (uguale a Car Scanner).
     */
    val decodeIntakeFlow6ACommanded: (ByteArray) -> Double? = { bytes -> supportedByte(bytes, 0, 1)?.let { it * 100.0 / 255.0 } }
    val decodeIntakeFlow6APosition: (ByteArray) -> Double? = { bytes -> supportedByte(bytes, 1, 2)?.let { it * 100.0 / 255.0 } }

    /**
     * PID 6D: controllo pressione carburante A. B-C comandata, D-E effettiva (×10 kPa, qui in MPa), F temperatura rail -40.
     * Reale: `070A980A1E58` → 27,12 / 25,90 MPa, 48 °C; in accelerazione `07234F236E43` → 90,39 / 90,70 MPa.
     * TODO(verify): la temperatura (F) oscilla fra 27 e 48 °C nella stessa guida, significato da confermare.
     */
    val decodeRail6DCommanded: (ByteArray) -> Double? = { bytes -> supportedWord(bytes, 0, 1)?.let { it / 100.0 } }
    val decodeRail6DActual: (ByteArray) -> Double? = { bytes -> supportedWord(bytes, 1, 3)?.let { it / 100.0 } }
    val decodeRail6DTemp: (ByteArray) -> Double? = { bytes -> supportedByte(bytes, 2, 5)?.let { it - 40.0 } }

    /**
     * PID 70: controllo pressione di sovralimentazione A (assoluta). B-C comandata, D-E effettiva, ×0,03125 kPa.
     * Reale: `070DB90CA3` → 109,78 / 101,09 kPa (Car Scanner: stessi valori).
     */
    val decodeBoost70Commanded: (ByteArray) -> Double? = { bytes -> supportedWord(bytes, 0, 1)?.let { it * 0.03125 } }
    val decodeBoost70Actual: (ByteArray) -> Double? = { bytes -> supportedWord(bytes, 1, 3)?.let { it * 0.03125 } }

    /** PID 71: turbina a geometria variabile A. B = comandata, C = effettiva, ·100/255 %. Reale: `1FF5F5` → 96,1 / 96,1 %. */
    val decodeVgt71Commanded: (ByteArray) -> Double? = { bytes -> supportedByte(bytes, 0, 1)?.let { it * 100.0 / 255.0 } }
    val decodeVgt71Actual: (ByteArray) -> Double? = { bytes -> supportedByte(bytes, 1, 2)?.let { it * 100.0 / 255.0 } }

    /**
     * PID 77: temperatura aria dopo intercooler banco 1 sensore 1 (B-40), supporto bit0. Reale: `013B` → 19 °C.
     * TODO(verify): Car Scanner mostrava 53 °C mentre noi leggevamo 30 °C nello stesso momento.
     */
    val decodeChargeAir77: (ByteArray) -> Double? = { bytes -> supportedByte(bytes, 0, 1)?.let { it - 40.0 } }

    /**
     * PID 7F: tempo di funzionamento motore. B-E totale, F-I al minimo (secondi, 4 byte). Restituito in ore.
     * Reale: `0300EF674C002BF380` → 4358,3 h totali / 800,2 h al minimo (Car Scanner: 181 g 14 h / 33 g 8 h).
     */
    val decodeRunTimeTotal7F: (ByteArray) -> Double? = { bytes -> supportedDword(bytes, 0, 1)?.let { it / 3600.0 } }
    val decodeRunTimeIdle7F: (ByteArray) -> Double? = { bytes -> supportedDword(bytes, 1, 5)?.let { it / 3600.0 } }

    /** PID 87: pressione assoluta collettore sensore A (256B+C)/32 kPa. Reale: `010CA3` → 101,09 kPa. */
    val decodeMap87A: (ByteArray) -> Double? = { bytes -> supportedWord(bytes, 0, 1)?.let { it / 32.0 } }

    /** PID 8E: coppia di attrito motore A-125 %. Reale: `86` → 9 %. */
    val decodeFrictionTorque: (ByteArray) -> Double? = { bytes ->
        if (bytes.isNotEmpty()) bytes.u(0) - 125.0 else null
    }

    /** PID 78: sensore EGT n (1-4) come decoder a valore singolo. */
    fun decodeEgt78Sensor(index: Int): (ByteArray) -> Double? = { bytes -> decodeEgt78(bytes).getOrNull(index) }

    val decodeDpf7AInlet: (ByteArray) -> Double? = { bytes -> decodeDpf7A(bytes)?.inletKpa }
    val decodeDpf7AOutlet: (ByteArray) -> Double? = { bytes -> decodeDpf7A(bytes)?.outletKpa }
}
