package vad.dashing.tbox

import org.junit.Assert.assertEquals
import org.junit.Test

class StockAvmWidgetTest {
    @Test
    fun installedPackageWinsOverCanMode() {
        assertEquals(
            StockAvmTarget.A10,
            resolveStockAvmTarget(
                a10Installed = true,
                a9Installed = false,
                mode = HeadUnitCanMode.Android9MbCan,
            ),
        )
        assertEquals(
            StockAvmTarget.A9,
            resolveStockAvmTarget(
                a10Installed = false,
                a9Installed = true,
                mode = HeadUnitCanMode.Android10Vhal,
            ),
        )
    }

    @Test
    fun missingPackagesFallBackToCanMode() {
        assertEquals(
            StockAvmTarget.A10,
            resolveStockAvmTarget(
                a10Installed = false,
                a9Installed = false,
                mode = HeadUnitCanMode.Android10Vhal,
            ),
        )
        assertEquals(
            StockAvmTarget.A9,
            resolveStockAvmTarget(
                a10Installed = false,
                a9Installed = false,
                mode = HeadUnitCanMode.Android9MbCan,
            ),
        )
    }

    @Test
    fun a9LaunchBlockedWhenCamdKeepsAvmOff() {
        assertEquals(
            true,
            stockAvmA9BlockedByCamdHold(
                camdInstalled = true,
                status = CamdServiceStatus(windows = emptyList(), avm = "stopped", keepAvm = true),
            ),
        )
    }

    @Test
    fun a9LaunchAllowedWhenCamdReportsKeepOff() {
        assertEquals(
            false,
            stockAvmA9BlockedByCamdHold(
                camdInstalled = true,
                status = CamdServiceStatus(windows = emptyList(), avm = "running", keepAvm = false),
            ),
        )
    }

    @Test
    fun a9LaunchBlockedWhenCamdInstalledAndStatusUnknown() {
        assertEquals(
            true,
            stockAvmA9BlockedByCamdHold(camdInstalled = true, status = null),
        )
    }

    @Test
    fun a9LaunchAllowedWhenCamdNotInstalledAndStatusUnknown() {
        assertEquals(
            false,
            stockAvmA9BlockedByCamdHold(camdInstalled = false, status = null),
        )
    }

    @Test
    fun a9LaunchPrefersLauncherIntentOverShowView() {
        assertEquals(
            StockAvmA9LaunchKind.LauncherActivity,
            resolveStockAvmA9LaunchKind(hasLauncherIntent = true, hasShowViewService = true),
        )
        assertEquals(
            StockAvmA9LaunchKind.LauncherActivity,
            resolveStockAvmA9LaunchKind(hasLauncherIntent = true, hasShowViewService = false),
        )
    }

    @Test
    fun a9LaunchFallsBackToShowViewWhenNoLauncherIntent() {
        assertEquals(
            StockAvmA9LaunchKind.ShowViewService,
            resolveStockAvmA9LaunchKind(hasLauncherIntent = false, hasShowViewService = true),
        )
        assertEquals(
            null,
            resolveStockAvmA9LaunchKind(hasLauncherIntent = false, hasShowViewService = false),
        )
    }

    @Test
    fun a9OverlayContextNeedsTrampolineActivity() {
        assertEquals(true, stockAvmA9NeedsTrampolineActivity(callerIsActivity = false))
        assertEquals(false, stockAvmA9NeedsTrampolineActivity(callerIsActivity = true))
    }
}
