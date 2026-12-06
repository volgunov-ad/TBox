package vad.dashing.tbox.automation

import vad.dashing.tbox.CanDataRepository
import vad.dashing.tbox.mbcan.UniversalCanRepository

/**
 * Live vehicle samples for [AutomationServiceReadyCatchUp.allowsVehicleStateForCatchUp].
 * Prefers the current HU backend; falls back to TBox when HU has no value yet.
 */
object AutomationServiceReadyCatchUpVehicle {
    fun speedKmh(): Float? =
        UniversalCanRepository.carSpeedState.value
            ?: CanDataRepository.carSpeed.value

    fun gearMode(): String? {
        val hu = UniversalCanRepository.gearBoxModeState.value?.trim().orEmpty()
        if (hu.isNotEmpty()) return hu
        val tbox = CanDataRepository.gearBoxMode.value.trim()
        return tbox.takeIf { it.isNotEmpty() }
    }
}
