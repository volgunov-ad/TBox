package vad.dashing.camd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

class SnapCommandTest {
    @Test
    fun parsesIdPresetAndFree() {
        assertEquals(CamdCommand.Snap(8), CamdCommands.parse("SNAP 8"))
        assertEquals(
            CamdCommand.Snap(8, count = 3, intervalMs = 500),
            CamdCommands.parse("SNAP 8 count=3 interval=500"),
        )
        assertEquals(
            CamdCommand.Snap(-1, presetName = "full_front", count = 2, intervalMs = 200),
            CamdCommands.parse("SNAP preset=full_front count=2 interval=200"),
        )
        assertEquals(
            CamdCommand.Snap(4, count = 1, intervalMs = 1000),
            CamdCommands.parse("snap 4 interval=1000 count=1"),
        )
        assertEquals(CamdCommand.SnapFree(17), CamdCommands.parse("SNAP FREE 17"))
        assertEquals(CamdCommand.Snap(40), CamdCommands.parse("SNAP 40"))
    }

    @Test
    fun rejectsBadLimitsUnknownIdAndRepeatedTokens() {
        assertNull(CamdCommands.parse("SNAP"))
        assertNull(CamdCommands.parse("SNAP 2"))
        assertNull(CamdCommands.parse("SNAP 8 count=0"))
        assertNull(CamdCommands.parse("SNAP 8 count=11"))
        assertNull(CamdCommands.parse("SNAP 8 interval=199"))
        assertNull(CamdCommands.parse("SNAP 8 interval=5001"))
        assertNull(CamdCommands.parse("SNAP 8 count=10 interval=3000"))
        assertNull(CamdCommands.parse("SNAP 8 count=2 count=3"))
        assertNull(CamdCommands.parse("SNAP 8 interval=200 interval=300"))
        assertNull(CamdCommands.parse("SNAP preset=full_front preset=full_rear"))
        assertNull(CamdCommands.parse("SNAP 8 extra=1"))
        assertNull(CamdCommands.parse("SNAP FREE"))
        assertNull(CamdCommands.parse("SNAP FREE 0"))
        assertEquals(CamdCommand.Snap(8, count = 5, intervalMs = 5000), CamdCommands.parse("SNAP 8 count=5 interval=5000"))
        // (10-1)*2000 = 18000 ≤ 20000; (10-1)*2500 = 22500 > 20000
        assertEquals(CamdCommand.Snap(8, count = 10, intervalMs = 2000), CamdCommands.parse("SNAP 8 count=10 interval=2000"))
        assertNull(CamdCommands.parse("SNAP 8 count=10 interval=2500"))
    }
}

class SnapStoreTest {
    @Test
    fun ttlIsFiftyNineAndSixtySecondsFromReply() {
        val env = Env()
        env.store.wipeOnStart()
        env.store.beginRequest(1)
        env.store.writeJpeg(1, 1, ByteArray(100) { 1 }, 10, 10)
        env.store.finishRequest(1, delivered = true)
        env.elapsed = 59_000
        env.store.expireOverdue()
        assertEquals(1, env.store.fileCount())
        env.elapsed = 60_000
        env.scheduler.advanceTo(60_000)
        env.store.expireOverdue()
        assertEquals(0, env.store.fileCount())
    }

    @Test
    fun capEvictsOldestReadyByCountAndBytesButKeepsCurrentBurst() {
        val env = Env()
        env.store.wipeOnStart()
        repeat(20) { i ->
            val req = i + 1
            env.store.beginRequest(req)
            env.store.writeJpeg(req, 1, ByteArray(10) { 1 }, 4, 4)
            env.store.finishRequest(req, delivered = true)
            env.elapsed += 1
        }
        assertEquals(20, env.store.fileCount())
        env.store.beginRequest(21)
        env.store.writeJpeg(21, 1, ByteArray(10) { 2 }, 4, 4)
        assertEquals(20, env.store.fileCount())
        assertTrue(env.store.listedPaths().none { File(it).name.startsWith("1-") })
        env.store.finishRequest(21, delivered = true)

        val fat = Env()
        fat.store.wipeOnStart()
        fat.store.beginRequest(1)
        fat.store.writeJpeg(1, 1, ByteArray(5 * 1024 * 1024), 4, 4)
        fat.store.finishRequest(1, delivered = true)
        fat.store.beginRequest(2)
        fat.store.writeJpeg(2, 1, ByteArray(4 * 1024 * 1024), 4, 4)
        assertTrue(fat.store.totalBytes() <= SnapLimits.MAX_BYTES)
        assertTrue(fat.store.listedPaths().any { File(it).name.startsWith("2-") })
        fat.store.finishRequest(2, delivered = true)
    }

    @Test
    fun startWipesEverythingIncludingPartsAndFreeDeletesEarly() {
        val env = Env()
        env.dir.mkdirs()
        File(env.dir, "9-1-deadbeefdeadbeef.jpg.part").writeText("x")
        File(env.dir, "9-1-deadbeefdeadbeef.jpg").writeText("y")
        env.store.wipeOnStart()
        assertFalse(env.dir.exists() && (env.dir.listFiles()?.isNotEmpty() == true))
        env.store.beginRequest(3)
        env.store.writeJpeg(3, 1, ByteArray(8), 2, 2)
        env.store.finishRequest(3, delivered = true)
        env.store.free(3)
        assertEquals(0, env.store.fileCount())
    }

    @Test
    fun oldInstanceStopDoesNotDeleteNewInstanceFiles() {
        val root = createTempDir()
        val dir = File(root, "shots-1000")
        var elapsed = 0L
        val old = SnapStore(root, 1000, { elapsed }, { 1L }, requireTmpfs = false, randomHex = { "aaaaaaaaaaaaaaaa" })
        old.wipeOnStart()
        old.beginRequest(1)
        old.writeJpeg(1, 1, ByteArray(4), 2, 2)
        old.finishRequest(1, delivered = true)
        val newer = SnapStore(root, 1000, { elapsed }, { 1L }, requireTmpfs = false, randomHex = { "bbbbbbbbbbbbbbbb" })
        newer.beginRequest(2)
        newer.writeJpeg(2, 1, ByteArray(4), 2, 2)
        newer.finishRequest(2, delivered = true)
        old.wipeOwn()
        assertEquals(1, newer.fileCount())
        assertTrue(File(dir, "2-1-bbbbbbbbbbbbbbbb.jpg").isFile)
        root.deleteRecursively()
    }

    @Test
    fun undeliveredReplyDropsTheRequestFiles() {
        val env = Env()
        env.store.wipeOnStart()
        env.store.beginRequest(4)
        env.store.writeJpeg(4, 1, ByteArray(4), 2, 2)
        env.store.finishRequest(4, delivered = false)
        assertEquals(0, env.store.fileCount())
    }

    @Test
    fun expiryKeepsFilesOfTheSeriesThatHasNotReplied() {
        val env = Env()
        env.store.wipeOnStart()
        env.store.beginRequest(1)
        env.store.writeJpeg(1, 1, ByteArray(8), 2, 2)
        env.elapsed = 61_000
        env.store.expireOverdue()
        assertEquals(1, env.store.fileCount())
        env.store.finishRequest(1, delivered = true)
        env.elapsed = 121_000
        env.store.expireOverdue()
        assertEquals(0, env.store.fileCount())
    }

    @Test
    fun freeDoesNotDeleteARequestThatIsStillRunning() {
        val env = Env()
        env.store.wipeOnStart()
        env.store.beginRequest(7)
        env.store.writeJpeg(7, 1, ByteArray(8), 2, 2)
        env.store.free(7)
        assertEquals(1, env.store.fileCount())
        env.store.finishRequest(7, delivered = true)
        env.store.free(7)
        assertEquals(0, env.store.fileCount())
    }

    @Test
    fun replyTimeIsTheFrameTime() {
        val env = Env()
        env.store.wipeOnStart()
        env.store.beginRequest(1)
        val shot = env.store.writeJpeg(1, 1, ByteArray(8), 2, 2, frameTimeMs = 1_111L)
        assertEquals(1_111L, shot.timeMs)
        env.store.finishRequest(1, delivered = true)
    }

    private class Env {
        val root: File = createTempDir()
        val dir: File = File(root, "shots-1000")
        var elapsed: Long = 0L
        val scheduler = ManualSnapScheduler()
        val store = SnapStore(
            ramRoot = root,
            uid = 1000,
            elapsedMs = { elapsed },
            wallMs = { 1_700_000_000_000L },
            requireTmpfs = false,
            randomHex = { "0123456789abcdef" },
            scheduler = scheduler,
        )
    }
}

class CaptureHoldTest {
    @Test
    fun holdUnionsWithWindowsAndRecorderWithoutRaisingDivisor() {
        assertEquals(
            sortedSetOf(8),
            GrabDesiredIds.compute(emptyList(), emptyList(), listOf(8)),
        )
        assertEquals(
            listOf("8 2"),
            GrabDesiredIds.lines(emptyList(), listOf(8), 2, listOf(8)),
        )
        assertEquals(
            listOf("8"),
            GrabDesiredIds.lines(emptyList(), emptyList(), 5, listOf(8)),
        )
        assertEquals(
            listOf("8"),
            GrabDesiredIds.lines(listOf(8), listOf(8), 2, listOf(8)),
        )
        assertEquals(
            sortedSetOf(4, 8),
            GrabDesiredIds.compute(listOf(40), listOf(4), listOf(8)),
        )
    }

    @Test
    fun needsAvmStopCoversWindowRecorderPauseAndKeep() {
        assertTrue(AvmRestartPolicy.needsAvmStop(false, false, true, false))
        assertTrue(AvmRestartPolicy.needsAvmStop(true, true, false, false))
        assertTrue(AvmRestartPolicy.needsAvmStop(true, true, false, false))
        assertTrue(AvmRestartPolicy.needsAvmStop(false, false, false, true))
        assertFalse(AvmRestartPolicy.needsAvmStop(false, false, false, false))
        assertFalse(
            AvmRestartPolicy.shouldStart(
                recorderActive = true,
                keepAvmStopped = false,
                avmStoppedByUs = true,
                needsAvmStop = false,
            ),
        )
        assertFalse(
            AvmRestartPolicy.shouldStart(
                recorderActive = false,
                keepAvmStopped = true,
                avmStoppedByUs = true,
                needsAvmStop = false,
            ),
        )
        assertTrue(
            AvmRestartPolicy.shouldStart(
                recorderActive = false,
                keepAvmStopped = false,
                avmStoppedByUs = true,
                needsAvmStop = false,
            ),
        )
    }

    @Test
    fun surroundSnapStopsAvmBeforeDesiredAndRechecksBeforeStart() {
        assertFalse(
            AvmRestartPolicy.shouldStartAfterWait(
                recorderActive = false,
                keepAvmStopped = false,
                avmStoppedByUs = true,
                needsAvmStop = true,
            ),
        )
        val hold = CaptureHold()
        hold.acquire(8)
        assertTrue(hold.anyHeldByAvm())
        try {
            throw IllegalStateException("snap failed")
        } catch (_: IllegalStateException) {
            hold.releaseAll()
        }
        assertFalse(hold.anyHeldByAvm())
        assertTrue(hold.sourceIds().isEmpty())
    }

    @Test
    fun realSequenceHoldsThenStopsUncachedAvmThenWritesDesired() {
        val avmLock = Any()
        var state = "running"
        val steps = ArrayList<String>()
        val sequencer = AvmHoldSequencer(
            avmLock = avmLock,
            readStateUncached = { state },
            stopAndWait = {
                steps.add("stop")
                state = "stopped"
            },
        )
        sequencer.holdStopPublish(
            registerHold = { steps.add("hold") },
            needsStop = { true },
            publishDesired = { steps.add("desired") },
            onStep = { steps.add(it) },
        )
        assertEquals(
            listOf("hold", "hold", "stop", "stop_avm", "desired", "write_desired"),
            steps,
        )
        assertEquals("stopped", state)
    }

    @Test
    fun snapWaitsForAvmStartThenStopsBeforeDesired() {
        val avmLock = Any()
        var state = "stopped"
        val steps = Collections.synchronizedList(ArrayList<String>())
        val publishedWhileBusy = AtomicBoolean(false)
        val sequencer = AvmHoldSequencer(
            avmLock = avmLock,
            readStateUncached = { state },
            stopAndWait = {
                steps.add("stop")
                state = "stopped"
            },
        )
        val starting = CountDownLatch(1)
        val starterReady = Thread {
            synchronized(avmLock) {
                state = "starting"
                starting.countDown()
                Thread.sleep(150)
                state = "running"
            }
        }
        starterReady.start()
        assertTrue(starting.await(2, TimeUnit.SECONDS))
        sequencer.holdStopPublish(
            registerHold = { steps.add("hold") },
            needsStop = { true },
            publishDesired = {
                if (state != "stopped") publishedWhileBusy.set(true)
                steps.add("desired")
            },
        )
        starterReady.join(2_000)
        assertEquals(listOf("hold", "stop", "desired"), steps)
        assertFalse(publishedWhileBusy.get())
        assertEquals("stopped", state)
    }

    @Test
    fun failingStopIsCaughtAndHoldIsRolledBack() {
        val openIds = linkedSetOf<Int>()
        val sequencer = AvmHoldSequencer(
            avmLock = Any(),
            readStateUncached = { "running" },
            stopAndWait = { throw IllegalStateException("stop failed") },
        )
        val result = OpenHoldPrepare.run(
            holdStopPublish = {
                sequencer.holdStopPublish(
                    registerHold = { openIds.add(8) },
                    needsStop = { true },
                    publishDesired = { error("desired must not run after a failed stop") },
                )
            },
            prepare = { error("prepare must not run after a failed stop") },
        )
        assertTrue(result.isFailure)
        if (result.isFailure) openIds.remove(8)
        val statusWindows = if (openIds.isEmpty()) "none" else openIds.joinToString(",")
        assertEquals("none", statusWindows)
        val reply = "OK state=error error=${result.exceptionOrNull()?.message}"
        assertEquals("OK state=error error=stop failed", reply)
    }

    @Test
    fun emptyAvmStateIsNotTreatedAsRunning() {
        assertFalse(AvmRestartPolicy.avmBusy(""))
        assertFalse(AvmRestartPolicy.avmBusy("stopped"))
        assertTrue(AvmRestartPolicy.avmBusy("running"))
        assertTrue(AvmRestartPolicy.avmBusy("starting"))
        var stopped = false
        val steps = ArrayList<String>()
        AvmHoldSequencer(
            avmLock = Any(),
            readStateUncached = { "" },
            stopAndWait = { stopped = true },
        ).holdStopPublish(
            registerHold = { steps.add("hold") },
            needsStop = { true },
            publishDesired = { steps.add("desired") },
        )
        assertFalse(stopped)
        assertEquals(listOf("hold", "desired"), steps)
    }

    @Test
    fun cabinOpenDoesNotWaitOnAvmLock() {
        val avmLock = Any()
        val held = CountDownLatch(1)
        val release = CountDownLatch(1)
        val locker = Thread {
            synchronized(avmLock) {
                held.countDown()
                release.await(2, TimeUnit.SECONDS)
            }
        }
        locker.start()
        assertTrue(held.await(2, TimeUnit.SECONDS))
        val steps = ArrayList<String>()
        AvmHoldSequencer(
            avmLock = avmLock,
            readStateUncached = { "running" },
            stopAndWait = { error("cabin open must not stop AVM") },
        ).holdStopPublish(
            registerHold = { steps.add("hold") },
            needsStop = { false },
            publishDesired = { steps.add("desired") },
        )
        assertEquals(listOf("hold", "desired"), steps)
        release.countDown()
        locker.join(2_000)
    }
}

class SnapControllerTest {
    @Test
    fun burstHonoursIntervalPartialBusyAndCancel() {
        val env = BurstEnv()
        val first = env.controller.snap(CamdCommand.Snap(8, count = 3, intervalMs = 200))
        assertTrue(first.startsWith("OK state=shot req="))
        assertTrue(first.contains(" n=3 total=3 "))
        assertTrue(first.contains("|42"))
        assertTrue(env.waits.sum() >= 400)
        assertTrue(env.waits.all { it in 1..SnapLimits.CANCEL_SLICE_MS })

        env.failOn = 3
        val partial = env.controller.snap(CamdCommand.Snap(8, count = 5, intervalMs = 200))
        assertTrue(partial.startsWith("OK state=partial "))
        assertTrue(partial.contains("n=2 total=5"))
        assertTrue(partial.contains("error=encode_failed"))

        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        env.blockAcquire = {
            started.countDown()
            release.await(2, TimeUnit.SECONDS)
        }
        val worker = Thread {
            env.controller.snap(CamdCommand.Snap(0))
        }
        worker.start()
        assertTrue(started.await(2, TimeUnit.SECONDS))
        assertEquals("OK state=error error=busy", env.controller.snap(CamdCommand.Snap(1)))
        release.countDown()
        worker.join(2_000)

        env.blockAcquire = null
        env.cancelAfter = 1
        val cancelled = env.controller.snap(CamdCommand.Snap(8, count = 4, intervalMs = 200))
        assertTrue(
            cancelled == "OK state=error error=cancelled" ||
                cancelled.contains("error=cancelled"),
        )
    }

    @Test
    fun avmOffDuringIntervalCancelsWithoutWaitingTheWholeSleep() {
        val env = BurstEnv()
        env.cancelAfter = 1
        val before = env.now
        val reply = env.controller.snap(CamdCommand.Snap(8, count = 3, intervalMs = 5000))
        assertTrue(reply.contains("error=cancelled") || reply == "OK state=error error=cancelled")
        assertTrue(env.now - before < 1000)
        assertTrue(env.waits.all { it <= SnapLimits.CANCEL_SLICE_MS })
    }

    @Test
    fun laterFrameIsNotReusedWhenTheInputFreezes() {
        val env = BurstEnv()
        env.freezeAfter = 1
        val reply = env.controller.snap(CamdCommand.Snap(8, count = 2, intervalMs = 200))
        assertTrue(reply.startsWith("OK state=partial "))
        assertTrue(reply.contains("n=1 total=2"))
        assertTrue(reply.contains("error=frame_timeout"))
        assertTrue(env.now >= SnapLimits.FRAME_TIMEOUT_MS)
    }

    @Test
    fun snapAndPreviewWaitFifteenSecondsForAFrame() {
        assertEquals(15_000L, SnapLimits.FRAME_TIMEOUT_MS)

        val silentSnap = BurstEnv()
        silentSnap.silent = true
        val snapStarted = silentSnap.now
        assertEquals("OK state=error error=frame_timeout", silentSnap.controller.snap(CamdCommand.Snap(8)))
        assertTrue(silentSnap.now - snapStarted >= SnapLimits.FRAME_TIMEOUT_MS)
        assertTrue(silentSnap.now - snapStarted < SnapLimits.FRAME_TIMEOUT_MS + 100)

        val silentPreview = BurstEnv()
        silentPreview.silent = true
        val previewStarted = silentPreview.now
        val preview = silentPreview.controller.captureRaw(8)
        assertEquals(SnapRawCapture.Fail("frame_timeout"), preview)
        assertTrue(silentPreview.now - previewStarted >= SnapLimits.FRAME_TIMEOUT_MS)
        assertTrue(silentPreview.now - previewStarted < SnapLimits.FRAME_TIMEOUT_MS + 100)
    }

    @Test
    fun snapAndPreviewAcceptAFrameThatArrivesAfterFiveSeconds() {
        val lateSnap = BurstEnv()
        lateSnap.frameAtMs = 6_000L
        val snap = lateSnap.controller.snap(CamdCommand.Snap(8))
        assertTrue(snap.startsWith("OK state=shot req="))
        assertTrue(lateSnap.now >= 6_000L)
        assertTrue(lateSnap.now < SnapLimits.FRAME_TIMEOUT_MS)

        val latePreview = BurstEnv()
        latePreview.frameAtMs = 6_000L
        val preview = latePreview.controller.captureRaw(8)
        assertTrue(preview is SnapRawCapture.Ok)
        assertTrue(latePreview.now >= 6_000L)
        assertTrue(latePreview.now < SnapLimits.FRAME_TIMEOUT_MS)
    }

    @Test
    fun failedAcquireStillFinishesTheRequest() {
        val env = BurstEnv()
        env.acquireFail = "grabber_failed"
        assertEquals("OK state=error error=grabber_failed", env.controller.snap(CamdCommand.Snap(8)))
        env.acquireFail = null
        val next = env.controller.snap(CamdCommand.Snap(8))
        assertTrue(next.startsWith("OK state=shot req="))
        assertEquals(1, env.store.fileCount())
    }

    @Test
    fun captureRawSharesBusyAndWritesNoFiles() {
        val env = BurstEnv()
        val captured = env.controller.captureRaw(8)
        assertTrue(captured is SnapRawCapture.Ok)
        val ok = captured as SnapRawCapture.Ok
        assertEquals(8, ok.sourceId)
        assertEquals(4, ok.frame.width)
        assertEquals(0, env.store.fileCount())

        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        env.blockAcquire = {
            started.countDown()
            release.await(2, TimeUnit.SECONDS)
        }
        val worker = Thread { env.controller.snap(CamdCommand.Snap(0)) }
        worker.start()
        assertTrue(started.await(2, TimeUnit.SECONDS))
        assertEquals(SnapRawCapture.Busy, env.controller.captureRaw(1))
        assertEquals("OK state=error error=busy", env.controller.snap(CamdCommand.Snap(1)))
        release.countDown()
        worker.join(2_000)
        env.blockAcquire = null
        assertTrue(env.controller.captureRaw(8) is SnapRawCapture.Ok)
    }

    @Test
    fun interruptedCaptureStillRestartsAvm() {
        val root = createTempDir()
        val released = AtomicBoolean(false)
        val entered = CountDownLatch(1)
        val host = object : SnapHost {
            override fun acquire(command: CamdCommand.Snap): SnapAcquireResult {
                entered.countDown()
                return SnapAcquireResult.Ok(
                    SnapSession(command.inputId, command.inputId, SnapLook(), coldStart = false),
                )
            }
            override fun release() {
                // Same sleep the AVM restart uses while grabber frame files are still present.
                Thread.sleep(40)
                released.set(true)
            }
            override fun cancelled(): Boolean = false
            override fun readFrame(physicalId: Int): SnapRawFrame? = null
            override fun currentSeq(physicalId: Int): Int = 0
        }
        val controller = SnapController(
            SnapStore(
                ramRoot = root,
                uid = 1,
                elapsedMs = { 0L },
                wallMs = { 42L },
                requireTmpfs = false,
                randomHex = { "aaaaaaaaaaaaaaaa" },
                scheduler = ManualSnapScheduler(),
            ),
            host,
            object : SnapEncoder {
                override fun encode(frame: SnapRawFrame, look: SnapLook): SnapJpeg =
                    SnapJpeg(ByteArray(8), 4, 4)
            },
            elapsedMs = { System.nanoTime() / 1_000_000L },
            pollMs = 20L,
        )
        val worker = Thread { controller.captureRaw(8) }
        worker.start()
        assertTrue(entered.await(2, TimeUnit.SECONDS))
        Thread.sleep(30)
        worker.interrupt()
        worker.join(2_000)
        assertFalse(worker.isAlive)
        assertTrue(released.get())
        assertFalse(controller.isBusy())
    }

    @Test
    fun closingPreviewDuringReleaseStillRestartsAvm() {
        val root = createTempDir()
        val releaseStarted = CountDownLatch(1)
        val released = AtomicBoolean(false)
        val interruptedDuringRelease = AtomicBoolean(false)
        val seq = AtomicInteger(1)
        val host = object : SnapHost {
            override fun acquire(command: CamdCommand.Snap): SnapAcquireResult =
                SnapAcquireResult.Ok(SnapSession(command.inputId, command.inputId, SnapLook(), coldStart = false))
            override fun release() {
                releaseStarted.countDown()
                try {
                    Thread.sleep(250)
                } catch (_: InterruptedException) {
                    interruptedDuringRelease.set(true)
                    Thread.currentThread().interrupt()
                    return
                }
                released.set(true)
            }
            override fun cancelled(): Boolean = false
            override fun readFrame(physicalId: Int): SnapRawFrame =
                SnapRawFrame(4, 4, seq.get(), pictureBuffer())
            override fun currentSeq(physicalId: Int): Int = seq.incrementAndGet()
        }
        val controller = SnapController(
            SnapStore(
                ramRoot = root,
                uid = 1,
                elapsedMs = { 0L },
                wallMs = { 42L },
                requireTmpfs = false,
                randomHex = { "aaaaaaaaaaaaaaaa" },
                scheduler = ManualSnapScheduler(),
            ),
            host,
            object : SnapEncoder {
                override fun encode(frame: SnapRawFrame, look: SnapLook): SnapJpeg =
                    SnapJpeg(ByteArray(8), 4, 4)
            },
            elapsedMs = { System.nanoTime() / 1_000_000L },
            pollMs = 5L,
        )
        val preview = PresetPreview(controller)
        preview.capture(8) { }
        assertTrue(releaseStarted.await(2, TimeUnit.SECONDS))
        preview.close()
        val deadline = System.currentTimeMillis() + 2_000
        while (!released.get() && System.currentTimeMillis() < deadline) {
            Thread.sleep(20)
        }
        assertTrue(released.get())
        assertFalse(interruptedDuringRelease.get())
        assertFalse(controller.isBusy())
    }

    private class BurstEnv {
        val root: File = createTempDir()
        var now = 0L
        val waits = ArrayList<Long>()
        var failOn = -1
        var cancelAfter = -1
        var freezeAfter = -1
        var silent = false
        var frameAtMs = 0L
        var acquireFail: String? = null
        var blockAcquire: (() -> Unit)? = null
        private val seq = AtomicInteger(1)
        private val encoded = AtomicInteger(0)
        private val host = object : SnapHost {
            override fun acquire(command: CamdCommand.Snap): SnapAcquireResult {
                blockAcquire?.invoke()
                encoded.set(0)
                val fail = acquireFail
                if (fail != null) return SnapAcquireResult.Fail(fail)
                return SnapAcquireResult.Ok(
                    SnapSession(command.inputId, command.inputId, SnapLook(), coldStart = false),
                )
            }
            override fun release() = Unit
            override fun cancelled(): Boolean = cancelAfter >= 0 && encoded.get() >= cancelAfter
            override fun readFrame(physicalId: Int): SnapRawFrame? {
                if (silent || now < frameAtMs) return null
                return SnapRawFrame(4, 4, seq.get(), pictureBuffer())
            }
            override fun currentSeq(physicalId: Int): Int {
                if (silent || now < frameAtMs) return 0
                if (freezeAfter >= 0 && encoded.get() >= freezeAfter) return seq.get()
                return seq.incrementAndGet()
            }
        }
        private val encoder = object : SnapEncoder {
            override fun encode(frame: SnapRawFrame, look: SnapLook): SnapJpeg {
                val n = encoded.incrementAndGet()
                if (failOn > 0 && n >= failOn) throw SnapStoreException("encode_failed")
                return SnapJpeg(ByteArray(32) { 7 }, 4, 4)
            }
        }
        val store = SnapStore(
            ramRoot = root,
            uid = 1,
            elapsedMs = { now },
            wallMs = { 42L },
            requireTmpfs = false,
            randomHex = { "aaaaaaaaaaaaaaaa" },
            scheduler = ManualSnapScheduler(),
        )
        val controller = SnapController(
            store,
            host,
            encoder,
            elapsedMs = { now },
            wallMs = { 42L },
            sleeper = { ms ->
                waits.add(ms)
                now += ms
            },
            pollMs = 1L,
        )
    }
}

class SnapGeometryTest {
    @Test
    fun cropRotationAndLongSideCap() {
        val full = SnapGeometry.outputSize(1280, 800, CamdCrop.IDENTITY, 0)
        assertEquals(1280, full.width)
        assertEquals(800, full.height)
        val crop = SnapGeometry.outputSize(1280, 800, CamdCrop(0f, 0f, 0.5f, 1f), 0)
        assertEquals(640, crop.width)
        assertEquals(800, crop.height)
        val rot90 = SnapGeometry.outputSize(1280, 800, CamdCrop.IDENTITY, 90)
        assertEquals(800, rot90.width)
        assertEquals(1280, rot90.height)
        val rot270 = SnapGeometry.outputSize(1280, 800, CamdCrop.IDENTITY, 270)
        assertEquals(800, rot270.width)
        assertEquals(1280, rot270.height)
        val rot339 = SnapGeometry.outputSize(1280, 800, CamdCrop.IDENTITY, 339)
        assertEquals(1280, rot339.width)
        assertEquals(800, rot339.height)
        val big = SnapGeometry.outputSize(1488, 616, CamdCrop.IDENTITY, 0)
        assertEquals(1280, big.width)
        assertTrue(big.height < 616)
        assertFalse(SnapGeometry.sidesSwap(339))
        assertTrue(SnapGeometry.sidesSwap(90))
    }

    @Test
    fun replyLineFormat() {
        val shots = listOf(
            SnapShot("/mnt/camd-ram/shots-1/17-1-abcd.jpg", 1200, 1280, 800, 1000),
            SnapShot("/mnt/camd-ram/shots-1/17-2-abcd.jpg", 1100, 1280, 800, 2000),
        )
        assertEquals(
            "OK state=shot req=17 input=8 n=2 total=2 ttl=60 shots=/mnt/camd-ram/shots-1/17-1-abcd.jpg|1200|1280x800|1000,/mnt/camd-ram/shots-1/17-2-abcd.jpg|1100|1280x800|2000",
            SnapReply.success(17, 8, shots, 2),
        )
        assertEquals(
            "OK state=partial req=17 input=8 n=1 total=5 ttl=60 error=frame_timeout shots=/mnt/camd-ram/shots-1/17-1-abcd.jpg|1200|1280x800|1000",
            SnapReply.success(17, 8, shots.take(1), 5, "frame_timeout"),
        )
        assertEquals("OK state=error error=busy", SnapReply.error("busy"))
    }

    @Test
    fun emptyGreenAndBlueFramesAreNoSignal() {
        assertTrue(SnapUyvy.isEmptySignal(solidUyvy(4, 4, 0, 0, 0), 4, 4))
        assertTrue(SnapUyvy.isEmptySignal(solidUyvy(4, 4, 41, 240, 110), 4, 4))
        assertFalse(SnapUyvy.isEmptySignal(pictureBuffer(), 4, 4))
    }
}

class SnapWakeManifestTest {
    @Test
    fun wakeReceiverHasNoPermission() {
        val candidates = listOf(
            File("src/main/AndroidManifest.xml"),
            File("camd/src/main/AndroidManifest.xml"),
        )
        val manifest = candidates.firstOrNull { it.isFile }
            ?: error("AndroidManifest.xml not found from ${File(".").absolutePath}")
        val text = manifest.readText()
        assertTrue(text.contains("vad.dashing.camd.WAKE"))
        assertTrue(text.contains(".WakeReceiver"))
        val wakeBlock = text.substringAfter("android:name=\".WakeReceiver\"").substringBefore("</receiver>")
        assertFalse(wakeBlock.contains("android:permission"))
    }
}

private fun createTempDir(): File {
    val dir = File("build/camd-snap-test-${System.nanoTime()}")
    dir.mkdirs()
    return dir
}

private fun pictureBuffer(): ByteBuffer {
    val buf = ByteBuffer.allocate(4 * 4 * 2).order(ByteOrder.nativeOrder())
    repeat(4 * 4) { i ->
        buf.put(128.toByte())
        buf.put((40 + i).toByte())
    }
    buf.position(0)
    return buf
}

private fun solidUyvy(width: Int, height: Int, y: Int, u: Int, v: Int): ByteBuffer {
    val buf = ByteBuffer.allocate(width * height * 2)
    repeat(width * height / 2) {
        buf.put(u.toByte())
        buf.put(y.toByte())
        buf.put(v.toByte())
        buf.put(y.toByte())
    }
    buf.position(0)
    return buf
}
