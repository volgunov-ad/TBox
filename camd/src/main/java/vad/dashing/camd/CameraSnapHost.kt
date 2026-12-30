package vad.dashing.camd

internal class CameraSnapHost(
    private val windows: CameraWindows,
) : SnapHost {
    override fun acquire(command: CamdCommand.Snap): SnapAcquireResult = windows.acquireCapture(command)

    override fun release() = windows.releaseCapture()

    override fun cancelled(): Boolean = windows.snapCancelled()

    override fun readFrame(physicalId: Int): SnapRawFrame? = SnapFrameReader.read(physicalId)

    override fun currentSeq(physicalId: Int): Int = SnapFrameReader.currentSeq(physicalId)
}
