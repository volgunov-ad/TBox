package vad.dashing.tbox.automation

import vad.dashing.tbox.ruEn

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import vad.dashing.tbox.dcl.DclBounds
import vad.dashing.tbox.dcl.DclLauncherApiRepository
import vad.dashing.tbox.dcl.DclUiState
import vad.dashing.tbox.externalapi.ExternalApiConstants

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class DclOverlayAndPackageSignalsTest {

    @Test
    fun catalogVersion_is20() {
        assertEquals(20, ExternalApiConstants.CATALOG_VERSION)
    }

    @Test
    fun catalog_exposesOverlayAndPackageSignals() {
        val overlay = AutomationSignalCatalog.get(AutomationSignalId.DCL_OVERLAY_OPEN)
        assertEquals(AutomationSignalValueType.STATE, overlay.id.valueType)
        assertEquals(setOf(AutomationSignalSource.APP), overlay.sources)
        assertEquals(listOf("off", "on"), overlay.stateOptions)
        assertEquals(ruEn("DCL: оверлей открыт", "DCL: overlay open"), overlay.label)
        assertEquals("dcl_overlay_open", AutomationSignalId.DCL_OVERLAY_OPEN.storageKey)
        assertEquals(
            ruEn("DCL: оверлей открыт", "DCL: overlay open"),
            AutomationParameterLabels.signalLabel(AutomationSignalId.DCL_OVERLAY_OPEN),
        )

        val left = AutomationSignalCatalog.get(AutomationSignalId.DCL_LEFT_PACKAGE)
        assertEquals(AutomationSignalValueType.STATE, left.id.valueType)
        assertEquals(emptyList<String>(), left.stateOptions)
        assertEquals("dcl_left_package", AutomationSignalId.DCL_LEFT_PACKAGE.storageKey)
        assertEquals(
            ruEn("DCL: пакет слева", "DCL: left package"),
            AutomationParameterLabels.signalLabel(AutomationSignalId.DCL_LEFT_PACKAGE),
        )

        val right = AutomationSignalCatalog.get(AutomationSignalId.DCL_RIGHT_PACKAGE)
        assertEquals("dcl_right_package", AutomationSignalId.DCL_RIGHT_PACKAGE.storageKey)
        assertEquals(
            ruEn("DCL: пакет справа", "DCL: right package"),
            AutomationParameterLabels.signalLabel(AutomationSignalId.DCL_RIGHT_PACKAGE),
        )

        val fg = AutomationSignalCatalog.get(AutomationSignalId.DCL_FOREGROUND_PACKAGE)
        assertEquals("dcl_foreground_package", AutomationSignalId.DCL_FOREGROUND_PACKAGE.storageKey)
        assertEquals(
            ruEn("DCL: пакет на экране", "DCL: foreground package"),
            AutomationParameterLabels.signalLabel(AutomationSignalId.DCL_FOREGROUND_PACKAGE),
        )

        assertEquals(AutomationSignalGroup.DCL, AutomationSignalCatalog.signalGroup(AutomationSignalId.DCL_OVERLAY_OPEN))
        assertEquals(AutomationSignalGroup.DCL, AutomationSignalCatalog.signalGroup(AutomationSignalId.DCL_LEFT_PACKAGE))
        assertEquals(AutomationSignalGroup.DCL, AutomationSignalCatalog.signalGroup(AutomationSignalId.DCL_RIGHT_PACKAGE))
        assertEquals(
            AutomationSignalGroup.DCL,
            AutomationSignalCatalog.signalGroup(AutomationSignalId.DCL_FOREGROUND_PACKAGE),
        )
    }

    @Test
    fun signalFlow_mapsOverlayOpen() = runBlocking {
        val key = AutomationSignalKey(
            AutomationSignalId.DCL_OVERLAY_OPEN,
            AutomationSignalSource.APP,
        )
        val flow = AutomationSignalReads.flowFor(key)
        assertTrue(flow != null)
        try {
            DclLauncherApiRepository.publishUiStateForTests(null)
            assertEquals(AutomationSignalValue.Unavailable, flow!!.first())

            // Missing overlayOpen on a live snapshot (older DCL) → Unavailable, not off.
            DclLauncherApiRepository.publishUiStateForTests(uiState(overlayOpen = null))
            assertEquals(AutomationSignalValue.Unavailable, flow.first())

            DclLauncherApiRepository.publishUiStateForTests(uiState(overlayOpen = true))
            assertEquals(AutomationSignalValue.State("on"), flow.first())

            DclLauncherApiRepository.publishUiStateForTests(uiState(overlayOpen = false))
            assertEquals(AutomationSignalValue.State("off"), flow.first())
        } finally {
            DclLauncherApiRepository.publishUiStateForTests(null)
        }
    }

    @Test
    fun signalFlow_mapsSplitAndForegroundPackages() = runBlocking {
        val leftKey = AutomationSignalKey(
            AutomationSignalId.DCL_LEFT_PACKAGE,
            AutomationSignalSource.APP,
        )
        val rightKey = AutomationSignalKey(
            AutomationSignalId.DCL_RIGHT_PACKAGE,
            AutomationSignalSource.APP,
        )
        val fgKey = AutomationSignalKey(
            AutomationSignalId.DCL_FOREGROUND_PACKAGE,
            AutomationSignalSource.APP,
        )
        val leftFlow = AutomationSignalReads.flowFor(leftKey)
        val rightFlow = AutomationSignalReads.flowFor(rightKey)
        val fgFlow = AutomationSignalReads.flowFor(fgKey)
        assertTrue(leftFlow != null)
        assertTrue(rightFlow != null)
        assertTrue(fgFlow != null)
        try {
            DclLauncherApiRepository.publishUiStateForTests(null)
            assertEquals(AutomationSignalValue.Unavailable, leftFlow!!.first())
            assertEquals(AutomationSignalValue.Unavailable, rightFlow!!.first())
            assertEquals(AutomationSignalValue.Unavailable, fgFlow!!.first())

            DclLauncherApiRepository.publishUiStateForTests(
                uiState(
                    overlayOpen = false,
                    leftPackage = "a.left",
                    rightPackage = "b.right",
                    foregroundPackage = "a.left",
                ),
            )
            assertEquals(AutomationSignalValue.State("a.left"), leftFlow.first())
            assertEquals(AutomationSignalValue.State("b.right"), rightFlow.first())
            assertEquals(AutomationSignalValue.State("a.left"), fgFlow.first())

            // Empty package name → Unavailable (same as foreground_app).
            DclLauncherApiRepository.publishUiStateForTests(
                uiState(
                    overlayOpen = false,
                    leftPackage = "",
                    rightPackage = "b.right",
                    foregroundPackage = "  ",
                ),
            )
            assertEquals(AutomationSignalValue.Unavailable, leftFlow.first())
            assertEquals(AutomationSignalValue.State("b.right"), rightFlow.first())
            assertEquals(AutomationSignalValue.Unavailable, fgFlow.first())
        } finally {
            DclLauncherApiRepository.publishUiStateForTests(null)
        }
    }

    private fun uiState(
        overlayOpen: Boolean?,
        leftPackage: String = "",
        rightPackage: String = "",
        foregroundPackage: String = "",
    ): DclUiState =
        DclUiState(
            screenMode = "split",
            foregroundPackage = foregroundPackage,
            leftPackage = leftPackage,
            rightPackage = rightPackage,
            topBarHeightPx = 51,
            bottomBarHeightPx = 82,
            adasPanelBounds = DclBounds.DEFAULT_ADAS.toCsv(),
            appAreaBounds = DclBounds.DEFAULT_APP_AREA.toCsv(),
            displayWidthPx = 1920,
            displayHeightPx = 1080,
            overlayOpen = overlayOpen,
            revision = 1L,
            updatedAtEpochMs = null,
            adasPanelVisible = true,
            topBarVisible = true,
            bottomBarVisible = true,
            immersive = false,
            notificationShadeExpanded = false,
        )
}
