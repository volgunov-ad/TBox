package vad.dashing.tbox.location

import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import vad.dashing.tbox.esp.EspCompanionRepository
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * Hard-iron centre and mount yaw for the ESP32 companion magnetometer.
 * Persisted on the head unit; firmware keeps sending raw `t:mag`.
 */
data class CompanionCompassCalibration(
    val hardIronCxUt: Float = 0f,
    val hardIronCyUt: Float = 0f,
    val fieldRefUt: Float = 0f,
    val hardIronReady: Boolean = false,
    val yawOffsetDeg: Float = 0f,
    val yawOffsetReady: Boolean = false,
    val calibratedAtEpochMs: Long = 0L,
) {
    val readyForDr: Boolean get() = hardIronReady && yawOffsetReady
}

object CompanionCompassCalibrationStore {
    private val _calibration = MutableStateFlow(CompanionCompassCalibration())
    val calibration: StateFlow<CompanionCompassCalibration> = _calibration.asStateFlow()

    fun update(next: CompanionCompassCalibration) {
        _calibration.value = next
    }

    fun reset() {
        _calibration.value = CompanionCompassCalibration()
        CompanionCompassHeading.resetFilter()
    }
}

object CompanionCompassMath {
    const val MAX_SAMPLE_AGE_MS = 1_000L
    const val FIELD_MIN_UT = 20f
    const val FIELD_MAX_UT = 70f
    const val FIELD_DEVIATION_UT = 15f
    const val MIN_HARD_IRON_SAMPLES = 24
    const val MIN_HARD_IRON_BINS = 6
    /** Pull toward absolute heading each DR step (same idea as phone compass). */
    const val HEADING_PULL = 0.25f

    data class HardIronFit(
        val cxUt: Float,
        val cyUt: Float,
        val fieldRefUt: Float,
    )

    fun wrap360(deg: Float): Float {
        var d = deg % 360f
        if (d < 0f) d += 360f
        return d
    }

    fun magneticHeadingDeg(hxUt: Float, hyUt: Float, calibration: CompanionCompassCalibration): Float {
        val x = hxUt - calibration.hardIronCxUt
        val y = hyUt - calibration.hardIronCyUt
        val raw = Math.toDegrees(atan2(y.toDouble(), x.toDouble())).toFloat()
        return wrap360(raw + calibration.yawOffsetDeg)
    }

    /**
     * Centroid hard-iron from a slow rotation of the sensor. Needs samples in
     * at least [MIN_HARD_IRON_BINS] of 8 heading bins.
     */
    fun fitHardIron(samples: List<Pair<Float, Float>>): HardIronFit? {
        if (samples.size < MIN_HARD_IRON_SAMPLES) return null
        val cx = samples.map { it.first }.average().toFloat()
        val cy = samples.map { it.second }.average().toFloat()
        if (!cx.isFinite() || !cy.isFinite()) return null
        val bins = BooleanArray(8)
        val radii = ArrayList<Float>(samples.size)
        for ((hx, hy) in samples) {
            val x = hx - cx
            val y = hy - cy
            val radius = hypot(x.toDouble(), y.toDouble()).toFloat()
            if (!radius.isFinite() || radius < 5f) continue
            radii.add(radius)
            val deg = wrap360(Math.toDegrees(atan2(y.toDouble(), x.toDouble())).toFloat())
            bins[((deg / 45f).toInt()) and 7] = true
        }
        if (bins.count { it } < MIN_HARD_IRON_BINS || radii.isEmpty()) return null
        return HardIronFit(cx, cy, radii.average().toFloat())
    }

    fun rejectReason(
        ok: Boolean,
        ageMs: Long,
        fieldUt: Float,
        calibration: CompanionCompassCalibration,
    ): String? {
        if (!ok) return "mag_not_ok"
        if (ageMs < 0L || ageMs > MAX_SAMPLE_AGE_MS) return "mag_stale"
        if (!calibration.readyForDr) return "uncalibrated"
        if (!fieldUt.isFinite() || fieldUt !in FIELD_MIN_UT..FIELD_MAX_UT) return "field_range"
        val ref = calibration.fieldRefUt
        if (ref > 1f && kotlin.math.abs(fieldUt - ref) > FIELD_DEVIATION_UT) return "field_disturbance"
        return null
    }
}

/**
 * Live calibrated companion heading with a light low-pass filter.
 */
object CompanionCompassHeading {
    private var filteredDeg: Float? = null

    fun resetFilter() {
        filteredDeg = null
    }

    fun calibratedHeadingDeg(nowElapsedMs: Long = SystemClock.elapsedRealtime()): Float? {
        val sample = EspCompanionRepository.lastMag.value
        val at = EspCompanionRepository.lastMagAtMs.value
        val calib = CompanionCompassCalibrationStore.calibration.value
        val age = if (at <= 0L) Long.MAX_VALUE else (nowElapsedMs - at).coerceAtLeast(0L)
        if (CompanionCompassMath.rejectReason(sample.ok, age, sample.fs, calib) != null) {
            return null
        }
        val raw = CompanionCompassMath.magneticHeadingDeg(sample.hx, sample.hy, calib)
        val prev = filteredDeg
        val next = if (prev == null) {
            raw
        } else {
            val delta = DriveCalibrationMath.wrapDeltaDeg(prev, raw)
            CompanionCompassMath.wrap360(prev + delta * 0.35f)
        }
        filteredDeg = next
        return next
    }

    fun rejectReasonNow(nowElapsedMs: Long = SystemClock.elapsedRealtime()): String? {
        val sample = EspCompanionRepository.lastMag.value
        val at = EspCompanionRepository.lastMagAtMs.value
        val age = if (at <= 0L) Long.MAX_VALUE else (nowElapsedMs - at).coerceAtLeast(0L)
        return CompanionCompassMath.rejectReason(
            ok = sample.ok,
            ageMs = age,
            fieldUt = sample.fs,
            calibration = CompanionCompassCalibrationStore.calibration.value,
        )
    }
}
