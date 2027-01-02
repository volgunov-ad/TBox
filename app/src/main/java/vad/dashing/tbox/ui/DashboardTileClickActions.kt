package vad.dashing.tbox.ui

import vad.dashing.tbox.FLOATING_SCREEN_WIDGET_DATA_KEY
import android.content.Context
import vad.dashing.tbox.AMBIENT_EFFECT_WIDGET_DATA_KEY
import vad.dashing.tbox.APP_LAUNCHER_WIDGET_DATA_KEY
import vad.dashing.tbox.APP_LIST_WIDGET_DATA_KEY
import vad.dashing.tbox.AVH_WIDGET_DATA_KEY
import vad.dashing.tbox.BLUETOOTH_TOGGLE_WIDGET_DATA_KEY
import vad.dashing.tbox.WIFI_TOGGLE_WIDGET_DATA_KEY
import vad.dashing.tbox.AmbientEffectActions
import vad.dashing.tbox.AndroidNavActions
import vad.dashing.tbox.DRIVE_MODE_CYCLE_WIDGET_DATA_KEY
import vad.dashing.tbox.DRIVE_MODE_WIDGET_DATA_KEY
import vad.dashing.tbox.ESP_OFF_WIDGET_DATA_KEY
import vad.dashing.tbox.FloatingDashboardWidgetConfig
import vad.dashing.tbox.HDC_WIDGET_DATA_KEY
import vad.dashing.tbox.HEADLIGHT_MODE_CYCLE_WIDGET_DATA_KEY
import vad.dashing.tbox.HIGH_BEAM_WIDGET_DATA_KEY
import vad.dashing.tbox.HMA_WIDGET_DATA_KEY
import vad.dashing.tbox.HVAC_AC_MAX_WIDGET_DATA_KEY
import vad.dashing.tbox.HVAC_SYNC_WIDGET_DATA_KEY
import vad.dashing.tbox.HeadlightMode
import vad.dashing.tbox.LDW_WIDGET_DATA_KEY
import vad.dashing.tbox.LKA_WIDGET_DATA_KEY
import vad.dashing.tbox.MIRROR_ADJUST_MODE_WIDGET_DATA_KEY
import vad.dashing.tbox.PARKING_RADAR_WIDGET_DATA_KEY
import vad.dashing.tbox.REAR_FOG_WIDGET_DATA_KEY
import vad.dashing.tbox.SCREENSAVER_WIDGET_DATA_KEY
import vad.dashing.tbox.ScreensaverActions
import vad.dashing.tbox.SettingsViewModel
import vad.dashing.tbox.TJA_ICA_WIDGET_DATA_KEY
import vad.dashing.tbox.WIPER_MAINTENANCE_WIDGET_DATA_KEY
import vad.dashing.tbox.ambientEffectDisplaySnapshotOf
import vad.dashing.tbox.isAndroidNavWidgetDataKey
import vad.dashing.tbox.mbcan.MbCanKnownVehiclePropertyId
import vad.dashing.tbox.mbcan.UniversalCanRepository
import vad.dashing.tbox.nextDriveModeCycleTarget
import vad.dashing.tbox.resolveDriveModeCycleCurrentRaw
import vad.dashing.tbox.resolveDriveModeWidgetOption
import vad.dashing.tbox.screensaverDisplaySnapshotOf

/**
 * Single-tap action of a tile. Shared by floating panels, main-screen panels and the «Плитки» tab
 * so that a new tile type cannot work on one of them and stay dead on another.
 *
 * @return false when the tile has no action of its own; the caller applies its panel default.
 */
internal fun performDashboardTileClick(
    context: Context,
    cfg: FloatingDashboardWidgetConfig,
    ambientSourceKey: String,
    settingsViewModel: SettingsViewModel,
): Boolean {
    when (cfg.dataKey) {
        "steeringWheelHeatWidget" -> sendToggleSteeringWheelHeat(context)
        MIRROR_ADJUST_MODE_WIDGET_DATA_KEY -> sendToggleMirrorAdjustMode(context)
        WIPER_MAINTENANCE_WIDGET_DATA_KEY -> sendToggleWiperMaintenance(context)
        PARKING_RADAR_WIDGET_DATA_KEY -> sendToggleParkingRadar(context)
        REAR_FOG_WIDGET_DATA_KEY -> sendToggleRearFog(context)
        AVH_WIDGET_DATA_KEY -> sendToggleAvh(context)
        WIFI_TOGGLE_WIDGET_DATA_KEY -> RadioTileActions.toggleWifi(context)
        BLUETOOTH_TOGGLE_WIDGET_DATA_KEY -> RadioTileActions.toggleBluetooth(context)
        HDC_WIDGET_DATA_KEY -> sendToggleHdc(context)
        ESP_OFF_WIDGET_DATA_KEY -> sendToggleEspOff(context)
        LDW_WIDGET_DATA_KEY -> sendToggleLaneMode(context, MbCanKnownVehiclePropertyId.LAS_MODE_LDW)
        LKA_WIDGET_DATA_KEY -> sendToggleLaneMode(context, MbCanKnownVehiclePropertyId.LAS_MODE_LKA)
        TJA_ICA_WIDGET_DATA_KEY -> sendToggleTjaIca(context)
        HMA_WIDGET_DATA_KEY, HIGH_BEAM_WIDGET_DATA_KEY -> sendToggleHma(context)
        HVAC_AC_MAX_WIDGET_DATA_KEY -> sendToggleHvacAcMax(context)
        "frontWindscreenHeatWidget" -> sendToggleFrontWindscreenHeat(context)
        "rearWindowMirrorsDefrostWidget" -> sendToggleRearWindowMirrorsDefrost(context)
        "hvacAirRecirculationWidget" -> sendToggleHvacAirRecirculation(context)
        "hvacAcWidget" -> sendToggleHvacAc(context)
        "hvacAcCleanWhenLockedWidget" -> sendToggleHvacAcCleanWhenLocked(context)
        "hvacAutoWidget" -> sendToggleHvacAuto(context)
        "hvacDefrosterFrontWidget" -> sendToggleHvacDefrosterFront(context)
        HVAC_SYNC_WIDGET_DATA_KEY -> sendToggleHvacSync(context)
        DRIVE_MODE_WIDGET_DATA_KEY -> {
            val selectedMode = resolveDriveModeWidgetOption(cfg.selectedDriveMode)
            sendSetMbCanProperty(
                context = context,
                propertyId = selectedMode.propertyId,
                value = selectedMode.propertyValue,
            )
        }
        DRIVE_MODE_CYCLE_WIDGET_DATA_KEY -> {
            val currentRaw = resolveDriveModeCycleCurrentRaw(
                UniversalCanRepository.carSettingsDriveMode.value,
                UniversalCanRepository.carSettingsDriveMode6dctWet.value,
                cfg.selectedDriveModes,
            )
            val nextMode = nextDriveModeCycleTarget(currentRaw, cfg.selectedDriveModes)
            sendSetMbCanProperty(
                context = context,
                propertyId = nextMode.propertyId,
                value = nextMode.propertyValue,
            )
        }
        HEADLIGHT_MODE_CYCLE_WIDGET_DATA_KEY -> {
            val next = HeadlightMode.nextInCycle(UniversalCanRepository.headlightModeRaw.value)
            sendSetMbCanProperty(
                context = context,
                propertyId = MbCanKnownVehiclePropertyId.LIGHTCONTROL,
                value = next.rawValue,
            )
        }
        APP_LAUNCHER_WIDGET_DATA_KEY -> {
            if (cfg.launcherAppPackage.isBlank()) return false
            launchAppFromWidget(context, cfg, settingsViewModel)
        }
        APP_LIST_WIDGET_DATA_KEY -> openAppListDialog(context)
        SCREENSAVER_WIDGET_DATA_KEY ->
            ScreensaverActions.show(context, screensaverDisplaySnapshotOf(cfg))
        FLOATING_SCREEN_WIDGET_DATA_KEY -> performFloatingScreenTileClick(context, cfg)
        AMBIENT_EFFECT_WIDGET_DATA_KEY ->
            AmbientEffectActions.toggle(context, ambientEffectDisplaySnapshotOf(cfg), ambientSourceKey)
        else -> {
            if (!isAndroidNavWidgetDataKey(cfg.dataKey)) return false
            AndroidNavActions.perform(context, cfg.dataKey)
        }
    }
    return true
}
