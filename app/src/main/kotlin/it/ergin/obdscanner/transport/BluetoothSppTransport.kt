package it.ergin.obdscanner.transport

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID

private val SPP_UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
private const val READ_POLL_INTERVAL_MS = 10L

class BluetoothSppTransport(
    private val adapter: BluetoothAdapter,
    private val device: BluetoothDevice,
) : ObdTransport {

    private var socket: BluetoothSocket? = null
    private var inputStream: InputStream? = null
    private var outputStream: OutputStream? = null

    override val isConnected: Boolean
        get() = socket?.isConnected == true

    /**
     * Prova in ordine socket sicuro, insicuro e il metodo riflessivo sul canale 1
     * (workaround noto per i cloni ELM327). Il fallback scatta se fallisce la
     * *connessione*, non solo la creazione del socket.
     */
    override suspend fun connect() = withContext(Dispatchers.IO) {
        // Su API 31+ richiede BLUETOOTH_SCAN: se manca non è bloccante.
        runCatching { adapter.cancelDiscovery() }

        val factories: List<() -> BluetoothSocket> = listOf(
            { device.createRfcommSocketToServiceRecord(SPP_UUID) },
            { device.createInsecureRfcommSocketToServiceRecord(SPP_UUID) },
            {
                device.javaClass
                    .getMethod("createRfcommSocket", Int::class.javaPrimitiveType)
                    .invoke(device, 1) as BluetoothSocket
            },
        )

        var lastError: Exception? = null
        for (factory in factories) {
            val s = try {
                factory()
            } catch (e: Exception) {
                lastError = e
                continue
            }
            try {
                s.connect()
                inputStream = s.inputStream
                outputStream = s.outputStream
                socket = s
                return@withContext
            } catch (e: IOException) {
                runCatching { s.close() }
                lastError = e
            } catch (e: SecurityException) {
                runCatching { s.close() }
                throw IOException("Permesso Bluetooth mancante", e)
            }
        }
        throw IOException(
            "Impossibile connettersi a ${device.address}: ${lastError?.message ?: "errore sconosciuto"}",
            lastError,
        )
    }

    override suspend fun write(cmd: String) = withContext(Dispatchers.IO) {
        val out = outputStream ?: throw IOException("Transport non connesso")
        out.write((cmd + "\r").toByteArray(Charsets.ISO_8859_1))
        out.flush()
    }

    /**
     * Legge fino al prompt '>'. Usa available() + delay invece di read() bloccante,
     * così il timeout scatta davvero e la coroutine resta cancellabile.
     */
    override suspend fun readUntilPrompt(timeoutMs: Long): String = withContext(Dispatchers.IO) {
        val inp = inputStream ?: throw IOException("Transport non connesso")
        val sb = StringBuilder()
        val buf = ByteArray(256)
        val deadline = System.currentTimeMillis() + timeoutMs
        var promptSeen = false
        while (!promptSeen) {
            val available = inp.available()
            if (available > 0) {
                val n = inp.read(buf, 0, minOf(available, buf.size))
                if (n < 0) throw IOException("Connessione Bluetooth chiusa")
                for (i in 0 until n) {
                    val ch = (buf[i].toInt() and 0xFF).toChar()
                    sb.append(ch)
                    if (ch == '>') {
                        promptSeen = true
                        break
                    }
                }
            } else {
                if (System.currentTimeMillis() >= deadline) {
                    throw IOException("Timeout in attesa del prompt ELM dopo ${timeoutMs} ms")
                }
                delay(READ_POLL_INTERVAL_MS)
            }
        }
        sb.toString()
    }

    override suspend fun close() = withContext(Dispatchers.IO) {
        runCatching { outputStream?.flush() }
        runCatching { inputStream?.close() }
        runCatching { outputStream?.close() }
        runCatching { socket?.close() }
        socket = null
        inputStream = null
        outputStream = null
    }
}
