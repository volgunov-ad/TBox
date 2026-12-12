package vad.dashing.tbox.update

import org.junit.Assert.assertEquals
import org.junit.Test

class UpdateOtaPathTest {
    @Test
    fun manifestAndApkPaths_matchAppStoreLayout() {
        assertEquals(
            "/release/apps/tbox-monitor/version.json",
            UpdateOtaPath.manifestPath(UpdateChannel.RELEASE),
        )
        assertEquals(
            "/dev/apps/tbox-monitor/version.json",
            UpdateOtaPath.manifestPath(UpdateChannel.DEVELOPMENT),
        )
        assertEquals(
            "/release/apps/tbox-monitor/tbox_monitor-v.1.2.29-ru.apk",
            UpdateOtaPath.apkPath(UpdateChannel.RELEASE, "tbox_monitor-v.1.2.29-ru.apk"),
        )
        assertEquals(
            "/dev/apps/tbox-monitor/tbox_monitor-v.1.2.29-en.apk",
            UpdateOtaPath.apkPath(UpdateChannel.DEVELOPMENT, "tbox_monitor-v.1.2.29-en.apk"),
        )
    }
}
