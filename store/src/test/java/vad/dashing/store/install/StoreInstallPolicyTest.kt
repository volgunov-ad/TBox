package vad.dashing.store.install

import org.junit.Assert.assertEquals
import org.junit.Test
import vad.dashing.store.dexopt.DexoptCodec

class StoreInstallPolicyTest {
    @Test
    fun asksOnlyWhenAdbReadyOnHeadUnit() {
        assertEquals(
            InstallTapDecision.ASK_COMPILE_AFTER_INSTALL,
            StoreInstallPolicy.onInstallTap(
                adbAvailable = true,
                isHeadUnit = true,
                isSelfUpdate = false,
                apkBytes = 10L,
                compileBusy = false,
            ),
        )
        assertEquals(
            InstallTapDecision.SYSTEM_INSTALL,
            StoreInstallPolicy.onInstallTap(
                adbAvailable = false,
                isHeadUnit = true,
                isSelfUpdate = false,
                apkBytes = 10L,
                compileBusy = false,
            ),
        )
    }

    @Test
    fun skipsQuestionForSelfUpdateBusyCompileLargeApkAndPhone() {
        assertEquals(
            InstallTapDecision.SYSTEM_INSTALL,
            StoreInstallPolicy.onInstallTap(true, true, isSelfUpdate = true, apkBytes = 10L, compileBusy = false),
        )
        assertEquals(
            InstallTapDecision.SYSTEM_INSTALL,
            StoreInstallPolicy.onInstallTap(true, true, isSelfUpdate = false, apkBytes = 10L, compileBusy = true),
        )
        assertEquals(
            InstallTapDecision.SYSTEM_INSTALL,
            StoreInstallPolicy.onInstallTap(
                true,
                true,
                isSelfUpdate = false,
                apkBytes = DexoptCodec.SPEED_MAX_APK_BYTES + 1,
                compileBusy = false,
            ),
        )
        assertEquals(
            InstallTapDecision.SYSTEM_INSTALL,
            StoreInstallPolicy.onInstallTap(true, isHeadUnit = false, isSelfUpdate = false, apkBytes = 10L, compileBusy = false),
        )
    }
}
