package vad.dashing.tbox.update

/**
 * Physical paths for Monitor APK OTA on the AppStore public share
 * (`BuildConfig.STORE_PUBLIC_KEY` / Mail.ru mirror), same layout as `:store`:
 *
 * ```
 * /release/apps/tbox-monitor/version.json
 * /dev/apps/tbox-monitor/<apk>
 * ```
 *
 * Road maps stay on the legacy OTA release share
 * (`BuildConfig.UPDATE_RELEASE_PUBLIC_KEY` → `/maps/…`).
 */
object UpdateOtaPath {
    const val APP_ID = "tbox-monitor"

    fun channelRoot(channel: UpdateChannel): String =
        when (channel) {
            UpdateChannel.RELEASE -> "/release"
            UpdateChannel.DEVELOPMENT -> "/dev"
        }

    fun manifestPath(channel: UpdateChannel): String =
        "${channelRoot(channel)}/apps/$APP_ID/version.json"

    fun apkPath(channel: UpdateChannel, apkFileName: String): String =
        "${channelRoot(channel)}/apps/$APP_ID/$apkFileName"
}
