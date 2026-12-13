package it.ergin.obdscanner.elm

sealed class ElmError : Exception() {
    object NoData : ElmError()
    object Stopped : ElmError()
    object UnableToConnect : ElmError()
    object CanError : ElmError()
    object BusBusy : ElmError()
    object BufferFull : ElmError()
    object UnknownCommand : ElmError()
    object Timeout : ElmError()
    data class GenericError(val raw: String) : ElmError()

    override val message: String
        get() = when (this) {
            is NoData -> "NO DATA"
            is Stopped -> "STOPPED"
            is UnableToConnect -> "UNABLE TO CONNECT"
            is CanError -> "CAN ERROR"
            is BusBusy -> "BUS BUSY"
            is BufferFull -> "BUFFER FULL"
            is UnknownCommand -> "?"
            is Timeout -> "TIMEOUT"
            is GenericError -> raw
        }

    companion object {
        fun parse(raw: String): ElmError? {
            val upper = raw.trim().uppercase()
            return when {
                upper.contains("NO DATA") -> NoData
                upper.contains("STOPPED") -> Stopped
                upper.contains("UNABLE TO CONNECT") -> UnableToConnect
                upper.contains("CAN ERROR") -> CanError
                upper.contains("BUS BUSY") -> BusBusy
                upper.contains("BUFFER FULL") -> BufferFull
                upper == "?" -> UnknownCommand
                upper.contains("<DATA ERROR") -> GenericError(raw.trim())
                upper.contains("ERROR") && !upper.startsWith("7") -> GenericError(raw.trim())
                else -> null
            }
        }
    }
}
