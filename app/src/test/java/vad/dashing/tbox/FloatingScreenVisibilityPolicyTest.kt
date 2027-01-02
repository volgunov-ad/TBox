package vad.dashing.tbox

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import vad.dashing.tbox.ui.isFloatingScreenCloseVisible

class FloatingScreenVisibilityPolicyTest {
    private val ids = FloatingScreens.IDS
    private val allEnabled = FloatingScreens.defaults().map { it.copy(enabled = true) }

    @Before
    fun setUp() {
        FloatingScreenController.attach { true }
        FloatingScreenController.apply(ids[0], FloatingScreenOp.SHOW)
    }

    @After
    fun tearDown() {
        FloatingScreenController.detach()
        FloatingDashboardTileEditRequestBus.clear()
    }

    private fun visible() = FloatingScreenController.policy.value.visible

    @Test
    fun startup_allFiveInNumberOrder() {
        val policy = FloatingScreenVisibilityPolicy().sync(allEnabled.reversed(), nowMs = 1000)
        assertEquals(3000L, policy.nextDueAtMs)
        assertTrue(policy.showDue(2999).visible.isEmpty())
        val shown = policy.showDue(3000)
        assertEquals(ids, shown.visible)
        assertNull(shown.nextDueAtMs)
    }

    @Test
    fun startup_respectsFlagsAndOwnDelay() {
        val screens = listOf(
            FloatingScreenConfig(ids[0]),
            FloatingScreenConfig(ids[1], enabled = true, settings = ScreenSettings(openOnStart = false)),
            FloatingScreenConfig(ids[2], enabled = true, settings = ScreenSettings(openOnStartDelaySeconds = 10)),
            FloatingScreenConfig(ids[3], enabled = true, settings = ScreenSettings(openOnStartDelaySeconds = 0)),
        )
        val policy = FloatingScreenVisibilityPolicy().sync(screens, nowMs = 0, firstShowAllowedAtMs = 5000)
        assertEquals(mapOf(ids[2] to 10_000L, ids[3] to 5000L), policy.pendingStart)
        assertEquals(listOf(ids[3]), policy.showDue(5000).visible)
        assertEquals(listOf(ids[3], ids[2]), policy.showDue(10_000).visible)
    }

    @Test
    fun lastShownIsOnTop() {
        var policy = FloatingScreenVisibilityPolicy().sync(FloatingScreens.defaults(), 0)
        listOf(ids[2], ids[0], ids[4], ids[1], ids[3], ids[2]).forEach { policy = policy.apply(it, FloatingScreenOp.SHOW) }
        assertEquals(listOf(ids[2], ids[0], ids[4], ids[1], ids[3]), policy.visible)
        policy = policy.apply(ids[2], FloatingScreenOp.TOGGLE).apply(ids[2], FloatingScreenOp.TOGGLE)
        assertEquals(ids[2], policy.visible.last())
    }

    @Test
    fun holds_keepOrderAndRememberCommands() {
        val base = FloatingScreenVisibilityPolicy().sync(allEnabled, 0).showDue(2000)
        listOf(base.copy(editorOpen = true), base.copy(suspended = true), base.copy(themeApplying = true)).forEach { held ->
            val changed = held.apply(ids[1], FloatingScreenOp.HIDE).apply(ids[0], FloatingScreenOp.HIDE)
                .apply(ids[0], FloatingScreenOp.SHOW)
            assertTrue(changed.visible.isEmpty())
            val released = changed.copy(editorOpen = false, suspended = false, themeApplying = false)
            assertEquals(listOf(ids[2], ids[3], ids[4], ids[0]), released.visible)
        }
    }

    @Test
    fun enabledSwitch_appliesOnlyOnChange() {
        var policy = FloatingScreenVisibilityPolicy().sync(FloatingScreens.defaults(), 0)
        val one = FloatingScreens.normalize(listOf(FloatingScreenConfig(ids[0], enabled = true)))
        policy = policy.sync(one, 10)
        assertEquals(listOf(ids[0]), policy.visible)
        policy = policy.apply(ids[0], FloatingScreenOp.HIDE).sync(one.map { it.copy(name = "x") }, 20)
        assertTrue(policy.visible.isEmpty())
        policy = policy.apply(ids[0], FloatingScreenOp.SHOW).sync(FloatingScreens.defaults(), 30)
        assertTrue(policy.visible.isEmpty())
    }

    @Test
    fun restart_restoresEnabledScreens() {
        val closed = FloatingScreenVisibilityPolicy().sync(allEnabled, 0).showDue(2000).hideAll()
        assertTrue(closed.visible.isEmpty())
        assertEquals(ids, FloatingScreenVisibilityPolicy().sync(allEnabled, 0).showDue(2000).visible)
    }

    @Test
    fun earlyCommand_winsOverStartup() {
        val policy = FloatingScreenVisibilityPolicy().apply(ids[0], FloatingScreenOp.HIDE).sync(allEnabled, 0)
        assertEquals(ids.drop(1), policy.showDue(2000).visible)
    }

    @Test
    fun editor_blockedInWindowMode() {
        var launched = false
        assertFalse(FloatingScreenController.openEditor(blocked = { true }, launch = { launched = true; true }, nowMs = 100))
        assertFalse(launched)
        assertEquals(listOf(ids[0]), visible())
    }

    @Test
    fun editor_hidesUntilClosed() {
        assertTrue(FloatingScreenController.openEditor({ false }, { true }, 100))
        FloatingScreenController.onEditorShown()
        FloatingScreenController.tickEditor(1_000_000)
        assertTrue(visible().isEmpty())
        FloatingScreenController.onEditorClosed()
        assertEquals(listOf(ids[0]), visible())
    }

    @Test
    fun editor_failedLaunchRestores() {
        assertFalse(FloatingScreenController.openEditor({ false }, { false }, 100))
        assertEquals(listOf(ids[0]), visible())

        FloatingDashboardTileEditRequestBus.post("p", 0, ids[0])
        FloatingScreenController.openEditor({ false }, { true }, 100)
        FloatingScreenController.tickEditor(100 + FloatingScreenEditorSession.LAUNCH_TIMEOUT_MS)
        assertEquals(listOf(ids[0]), visible())
        assertNull(FloatingDashboardTileEditRequestBus.pending.value)
    }

    @Test
    fun editor_leavingMainActivityRestores() {
        FloatingScreenController.openEditor({ false }, { true }, 100)
        FloatingScreenController.onEditorShown()
        FloatingScreenController.onEditorLeft(200)
        FloatingScreenController.onEditorShown()
        FloatingScreenController.tickEditor(10_000)
        assertTrue(visible().isEmpty())
        FloatingScreenController.onEditorLeft(20_000)
        FloatingScreenController.tickEditor(20_000 + FloatingScreenEditorSession.LEAVE_GRACE_MS)
        assertEquals(listOf(ids[0]), visible())
    }

    @Test
    fun editor_staysHiddenDuringPickers() {
        FloatingScreenController.openEditor({ false }, { true }, 100)
        FloatingScreenController.onEditorShown()
        FloatingScreenController.onResultRequested(200)
        FloatingScreenController.onEditorLeft(300)
        FloatingScreenController.tickEditor(60_000)
        assertTrue(visible().isEmpty())
        FloatingScreenController.onResultReturned()
        FloatingScreenController.onPickerStarted(70_000)
        FloatingScreenController.onEditorClosed()
        assertTrue(visible().isEmpty())
        FloatingScreenController.onPickerFinished()
        assertEquals(listOf(ids[0]), visible())
    }

    @Test
    fun editRequest_namesOwner() {
        assertEquals(TileEditOwner.FLOATING_PANEL, TileEditRequest("p", 1).owner)
        assertEquals(TileEditOwner.FLOATING_SCREEN, TileEditRequest("p", 1, ids[0]).owner)
    }

    @Test
    fun hiddenClose_returnsInEditOrAfterHold() {
        assertFalse(isFloatingScreenCloseVisible(showClose = false, panelEditing = false, revealed = false))
        assertTrue(isFloatingScreenCloseVisible(showClose = false, panelEditing = true, revealed = false))
        assertTrue(isFloatingScreenCloseVisible(showClose = false, panelEditing = false, revealed = true))
        assertTrue(isFloatingScreenCloseVisible(showClose = true, panelEditing = false, revealed = false))
    }
}
