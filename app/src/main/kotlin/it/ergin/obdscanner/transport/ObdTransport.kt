package it.ergin.obdscanner.transport

interface ObdTransport {
    val isConnected: Boolean
    suspend fun connect()
    suspend fun write(cmd: String)
    suspend fun readUntilPrompt(timeoutMs: Long = 2000): String
    suspend fun close()
}
