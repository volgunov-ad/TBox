package vad.dashing.tbox.bluetooth

/**
 * Pure contacts-sync decisions shared by the in-process A9 path, the A10 ADB helper and unit tests.
 * A previous SAVED / downloaded flag is not success by itself.
 */
object ContactsSyncLogic {
    const val A10_CONN_CONNECTED = 2
    const val A10_STATE_LOADING = 1
    const val A10_STATE_FINISHED = 2
    const val A10_STATE_SAVED = 4
    const val A9_SYNC_DONE = 2

    @JvmStatic
    fun a10PhoneConnected(connState: Int): Boolean = connState == A10_CONN_CONNECTED

    @JvmStatic
    fun a10SawChange(beforeState: Int, beforeTotal: Int, state: Int, total: Int): Boolean =
        state != beforeState || total != beforeTotal || state == A10_STATE_LOADING

    @JvmStatic
    fun a10AcceptSaved(sawChange: Boolean, state: Int): Boolean =
        sawChange && state == A10_STATE_SAVED

    @JvmStatic
    fun a9SawReload(beforeSize: Int, size: Int, downloaded: Boolean, syncState: Int): Boolean =
        size != beforeSize || !downloaded || syncState == 1

    @JvmStatic
    fun a9Accept(sawReload: Boolean, downloaded: Boolean, syncState: Int): Boolean =
        sawReload && downloaded && syncState == A9_SYNC_DONE
}
