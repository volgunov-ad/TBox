package vad.dashing.camd

internal class CameraSnapHost(
    private val windows: CameraWindows,
) : SnapHost {
    private var frames: SnapMappedFrames? = null

    override fun acquire(command: CamdCommand.Snap): SnapAcquireResult {
        val result = windows.acquireCapture(command)
        if (result is SnapAcquireResult.Ok) {
            frames?.close()
            frames = SnapMappedFrames(result.session.physicalId)
        }
        return result
    }

    override fun release() {
        frames?.close()
        frames = null
        windows.releaseCapture()
    }

    override fun cancelled(): Boolean = windows.snapCancelled()

    override fun readFrame(physicalId: Int): SnapRawFrame? = frames?.read()

    override fun currentSeq(physicalId: Int): Int = frames?.currentSeq() ?: 0
}
