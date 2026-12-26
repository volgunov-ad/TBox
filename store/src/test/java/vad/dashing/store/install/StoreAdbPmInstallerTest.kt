package vad.dashing.store.install

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import vad.dashing.tbox.adb.AdbShellResult

class StoreAdbPmInstallerTest {
    @Test
    fun installCommandQuotesPathAndReplaces() {
        val command = StoreAdbPmInstaller.installCommand("/sdcard/Android/data/vad.dashing.store/files/a b.apk")
        assertEquals(
            "pm install -r '/sdcard/Android/data/vad.dashing.store/files/a b.apk'",
            command,
        )
        assertEquals(
            "cp '/sdcard/a.apk' '/data/local/tmp/dashing-store-install.apk' && chmod 644 '/data/local/tmp/dashing-store-install.apk'",
            StoreAdbPmInstaller.copyToTmpCommand("/sdcard/a.apk"),
        )
        assertEquals(
            "rm -f '/data/local/tmp/dashing-store-install.apk'",
            StoreAdbPmInstaller.removeTmpApkCommand(),
        )
    }

    @Test
    fun successRequiresSuccessWithoutFailure() {
        assertTrue(
            StoreAdbPmInstaller.isSuccess(AdbShellResult("Success\n", "", 0, true)),
        )
        assertFalse(
            StoreAdbPmInstaller.isSuccess(
                AdbShellResult("Failure [INSTALL_FAILED_INVALID_APK]\n", "", 1, true),
            ),
        )
    }
}
