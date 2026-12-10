package vad.dashing.tbox.wifimodem

/**
 * Whether the TBox MDC path can serve net/APN queries and AT modem control.
 *
 * Intentional STOP/SUSPEND (confirmed or configured auto-*) makes MDC silent:
 * silence-clear must not wipe «Модем → Данные», and AT modem restart will not work.
 */
object MdcModemPath {
    fun isUnavailable(
        mdcStopped: Boolean,
        mdcSuspended: Boolean,
        autoStopMdc: Boolean,
        autoSuspendMdc: Boolean,
    ): Boolean = mdcStopped || mdcSuspended || autoStopMdc || autoSuspendMdc
}
