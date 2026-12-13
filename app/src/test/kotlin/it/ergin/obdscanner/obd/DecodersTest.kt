package it.ergin.obdscanner.obd

import it.ergin.obdscanner.obd.pid.Decoders
import org.junit.Assert.*
import org.junit.Test

class DecodersTest {

    @Test
    fun `decodeRpm 0C84 = 801 rpm`() {
        val bytes = byteArrayOf(0x0C, 0x84.toByte())
        assertEquals(801.0, Decoders.decodeRpm(bytes)!!, 0.001)
    }

    @Test
    fun `decodeRpm idle ~850 rpm`() {
        // (256*0x0D + 0x48)/4 = (3328+72)/4 = 850
        val bytes = byteArrayOf(0x0D, 0x48)
        assertEquals(850.0, Decoders.decodeRpm(bytes)!!, 0.001)
    }

    @Test
    fun `decodeSpeed 50 kmh`() {
        val bytes = byteArrayOf(0x32)
        assertEquals(50.0, Decoders.decodeSpeed(bytes)!!, 0.001)
    }

    @Test
    fun `decodeEngineLoad 50 percent`() {
        // 128*100/255 ≈ 50.2%
        val bytes = byteArrayOf(0x80.toByte())
        assertEquals(50.196, Decoders.decodeEngineLoad(bytes)!!, 0.01)
    }

    @Test
    fun `decodeCoolantTemp 65 C`() {
        // 65 + 40 = 0x69 = 105
        val bytes = byteArrayOf(0x69)
        assertEquals(65.0, Decoders.decodeCoolantTemp(bytes)!!, 0.001)
    }

    @Test
    fun `decodeCoolantTemp minus 40 at zero`() {
        assertEquals(-40.0, Decoders.decodeCoolantTemp(byteArrayOf(0x00))!!, 0.001)
    }

    @Test
    fun `decodeIntakeTemp 30 C`() {
        // 30 + 40 = 70 = 0x46
        val bytes = byteArrayOf(0x46)
        assertEquals(30.0, Decoders.decodeIntakeTemp(bytes)!!, 0.001)
    }

    @Test
    fun `decodeOilTemp 74 C`() {
        // 74 + 40 = 114 = 0x72
        val bytes = byteArrayOf(0x72)
        assertEquals(74.0, Decoders.decodeOilTemp(bytes)!!, 0.001)
    }

    @Test
    fun `decodeMap 101 kPa`() {
        val bytes = byteArrayOf(0x65)
        assertEquals(101.0, Decoders.decodeMap(bytes)!!, 0.001)
    }

    @Test
    fun `decodeMaf 7_5 g_s`() {
        // (256*0x02 + 0xEE)/100 = (512+238)/100 = 7.5
        val bytes = byteArrayOf(0x02, 0xEE.toByte())
        assertEquals(7.5, Decoders.decodeMaf(bytes)!!, 0.001)
    }

    @Test
    fun `decodeRailPressure typical diesel`() {
        // 10*(256*0x0A + 0xF0) = 10*(2560+240) = 28000 kPa
        val bytes = byteArrayOf(0x0A, 0xF0.toByte())
        assertEquals(28000.0, Decoders.decodeRailPressure(bytes)!!, 0.001)
    }

    @Test
    fun `decodeEgrCommanded 20 percent`() {
        // 20% → A*100/255 = 20 → A = 51 = 0x33
        val bytes = byteArrayOf(0x33)
        assertEquals(20.0, Decoders.decodeEgrCommanded(bytes)!!, 0.5)
    }

    @Test
    fun `decodeFuelLevel 50 percent`() {
        // 128*100/255 ≈ 50.2%
        val bytes = byteArrayOf(0x80.toByte())
        assertEquals(50.196, Decoders.decodeFuelLevel(bytes)!!, 0.01)
    }

    @Test
    fun `decodeModuleVoltage 12_436 V`() {
        // (256*0x30 + 0x94)/1000 = (12288+148)/1000 = 12.436
        val bytes = byteArrayOf(0x30, 0x94.toByte())
        assertEquals(12.436, Decoders.decodeModuleVoltage(bytes)!!, 0.001)
    }

    @Test
    fun `decodeAmbientTemp 10 C`() {
        // 10 + 40 = 50 = 0x32
        val bytes = byteArrayOf(0x32)
        assertEquals(10.0, Decoders.decodeAmbientTemp(bytes)!!, 0.001)
    }

    @Test
    fun `decodeFuelRate 1_25 L_h`() {
        // (256*0x00 + 0xFA)/20 = 250/20 = 12.5 ... wait
        // (256*0 + 25)/20 = 1.25 → 25 = 0x19
        val bytes = byteArrayOf(0x00, 0x19)
        assertEquals(1.25, Decoders.decodeFuelRate(bytes)!!, 0.001)
    }

    @Test
    fun `decodeRuntime 300 s`() {
        // 256*1 + 44 = 300
        val bytes = byteArrayOf(0x01, 0x2C)
        assertEquals(300.0, Decoders.decodeRuntime(bytes)!!, 0.001)
    }

    @Test
    fun `decodeTorqueReference 360 Nm`() {
        // 256*1 + 104 = 360
        val bytes = byteArrayOf(0x01, 0x68)
        assertEquals(360.0, Decoders.decodeTorqueReference(bytes)!!, 0.001)
    }

    @Test
    fun `decodeTorqueDriver 0 percent`() {
        // A-125 = 0 → A = 125 = 0x7D
        val bytes = byteArrayOf(0x7D)
        assertEquals(0.0, Decoders.decodeTorqueDriver(bytes)!!, 0.001)
    }

    @Test
    fun `decodeEgt78 uses bit0 for sensor 1 and fixed positions`() {
        // Solo sensore 2 supportato: i suoi byte restano in posizione D-E.
        val bytes = byteArrayOf(0x02, 0x00, 0x00, 0x0C, 0x2E, 0x00, 0x00, 0x00, 0x00)
        val temps = Decoders.decodeEgt78(bytes)
        assertNull(temps[0])
        assertEquals(271.8, temps[1] ?: 0.0, 0.01) // (0x0C2E)/10 − 40
        assertNull(temps[2])
        assertNull(temps[3])
    }

    @Test
    fun `decodeAftertreatment8B regen active`() {
        val bytes = byteArrayOf(0x01, 0x00, 0x05, 0x00, 0xDC.toByte())
        val status = Decoders.decodeAftertreatment8B(bytes)
        assertTrue(status.regenActive)
        assertEquals(5, status.averageDistanceBetweenRegens)
        assertEquals(220, status.averageTimeBetweenRegens)
    }

    @Test
    fun `decodeAftertreatment8B regen inactive`() {
        val bytes = byteArrayOf(0x00, 0x00, 0x05, 0x00, 0xDC.toByte())
        val status = Decoders.decodeAftertreatment8B(bytes)
        assertFalse(status.regenActive)
    }

    @Test
    fun `decodeDpf7A delta is signed and unsupported values are null`() {
        // Supporto 0x07: Δp, ingresso, uscita. Δp 0xFFC4 = −60 → −0,60 kPa.
        val data = Decoders.decodeDpf7A(byteArrayOf(0x07, 0xFF.toByte(), 0xC4.toByte(), 0x03, 0x20, 0x00, 0x64))
        assertNotNull(data)
        assertEquals(-0.60, data?.deltaKpa ?: 0.0, 1e-9)
        assertEquals(8.00, data?.inletKpa ?: 0.0, 1e-9)
        assertEquals(1.00, data?.outletKpa ?: 0.0, 1e-9)

        val onlyDelta = Decoders.decodeDpf7A(byteArrayOf(0x01, 0x01, 0x04, 0x00, 0x00, 0x00, 0x00))
        assertEquals(2.60, onlyDelta?.deltaKpa ?: 0.0, 1e-9)
        assertNull(onlyDelta?.inletKpa)
        assertNull(onlyDelta?.outletKpa)
        assertNull(Decoders.decodeDpf7A(byteArrayOf(0x00, 0x01, 0x04)))
    }

    @Test
    fun `decodeDpf7C bit0 inlet bit1 outlet`() {
        // (0x1C20)/10 − 40 = 680 °C ; (0x1770)/10 − 40 = 560 °C
        val temps = Decoders.decodeDpf7C(byteArrayOf(0x03, 0x1C, 0x20, 0x17, 0x70))
        assertEquals(680.0, temps[0] ?: 0.0, 1e-9)
        assertEquals(560.0, temps[1] ?: 0.0, 1e-9)
        assertNull(Decoders.decodeDpf7CInlet(byteArrayOf(0x02, 0x1C, 0x20, 0x17, 0x70)))
    }

    @Test
    fun `decoders return null for empty input`() {
        assertNull(Decoders.decodeRpm(byteArrayOf()))
        assertNull(Decoders.decodeSpeed(byteArrayOf()))
        assertNull(Decoders.decodeCoolantTemp(byteArrayOf()))
    }
}
