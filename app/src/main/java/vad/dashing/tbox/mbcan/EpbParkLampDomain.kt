package vad.dashing.tbox.mbcan

/**
 * EPB park lamp status.
 *
 * Primary A9 source: ICM `MBVehicleIcmAlarmInfo.nICM_7_InfoDisplay` (type 49, journal
 * 2026-12-01 22:40): **40** is pushed for ~4 s when the parking brake is applied, **39**
 * for ~4 s while it is releasing, then the cluster falls back to **0** while the brake
 * stays applied (the TBox frame `0x393` bit `0x10` keeps reporting "applied" the whole
 * time, so the brake really stays on). The value is therefore an *event*, not a level:
 * 40 latches on, 39 latches off, 0 keeps the last known state. Only 0 / 39 / 40 were
 * observed over mbCAN in that journal; any other value also decodes to `null`.
 *
 * Fallback A9 source: `MBCanVehicleBcmStatus.getEPBParkLampSts` (BCM type 21). Assumed
 * CEM-switch scale (**2** on / **0,1** off); on this car it stayed **0** while the brake
 * was applied, so it is only consulted when the ICM value is unavailable.
 */
object EpbParkLampDomain {
    const val ICM_INFO_DISPLAY_APPLIED = 40
    const val ICM_INFO_DISPLAY_RELEASING = 39
    const val ICM_INFO_DISPLAY_NORMAL = 0

    fun decodeOn(raw: Int): Boolean? = when (raw) {
        2 -> true
        0, 1 -> false
        else -> null
    }

    /**
     * `nICM_7_InfoDisplay` → EPB event. **40** applied (latch on), **39** releasing
     * (latch off). **0** (sent ~4 s after each event while the brake stays applied) and
     * every other value are "no EPB message" and decode to `null`, so the caller keeps
     * the previous state instead of dropping the lamp ~4 s after the brake was applied.
     * (The TBox frame `0x393` is a different, bit-mapped value — see `CanFramesProcess`.)
     */
    fun decodeIcmInfoDisplayApplied(raw: Int): Boolean? = when (raw) {
        ICM_INFO_DISPLAY_APPLIED -> true
        ICM_INFO_DISPLAY_RELEASING -> false
        else -> null
    }
}
