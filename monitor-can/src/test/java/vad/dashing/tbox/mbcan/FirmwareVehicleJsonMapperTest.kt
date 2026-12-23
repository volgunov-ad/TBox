package vad.dashing.tbox.mbcan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Explicit mbCAN→VHAL maps and intentional absences (no send.json on unit-test hosts).
 * Robolectric stubs [android.util.Log] used when [FirmwareVehicleJsonMapper] probes firmware JSON.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class FirmwareVehicleJsonMapperTest {

    @Test
    fun hvacFrontOff_resolvesStockReadAndWriteIds() {
        assertEquals(
            289_415_175,
            FirmwareVehicleJsonMapper.resolveReadPropertyId(MbCanKnownVehiclePropertyId.HVAC_FRONT_OFF),
        )
        assertEquals(
            289_415_301,
            FirmwareVehicleJsonMapper.resolveWritePropertyId(MbCanKnownVehiclePropertyId.HVAC_FRONT_OFF),
        )
    }

    @Test
    fun hvacBlowerDelay_resolvesStockAcCleanWhenLockedIds() {
        assertEquals(
            289_415_189,
            FirmwareVehicleJsonMapper.resolveReadPropertyId(MbCanKnownVehiclePropertyId.HVAC_BLOWER_DELAY),
        )
        assertEquals(
            289_412_666,
            FirmwareVehicleJsonMapper.resolveWritePropertyId(MbCanKnownVehiclePropertyId.HVAC_BLOWER_DELAY),
        )
    }

    @Test
    fun anionPurify_resolvesSeparateStockReadAndWriteIds() {
        assertEquals(
            289_415_191,
            FirmwareVehicleJsonMapper.resolveReadPropertyId(MbCanKnownVehiclePropertyId.HVAC_AQS),
        )
        assertEquals(
            289_415_310,
            FirmwareVehicleJsonMapper.resolveWritePropertyId(MbCanKnownVehiclePropertyId.HVAC_AQS),
        )
    }

    @Test
    fun driveMode6dctWet_usesSameTPropertyForReadAndWrite_asStockCarSettings() {
        // Stock A10 CarSettings registers/reads T_0401_IHU_9_DriveMode_6DCT_Wet for both directions.
        assertEquals(
            289_412_692,
            FirmwareVehicleJsonMapper.resolveReadPropertyId(MbCanKnownVehiclePropertyId.VEHICLE_DRIVEMODE_6DCT_WET),
        )
        assertEquals(
            289_412_692,
            FirmwareVehicleJsonMapper.resolveWritePropertyId(MbCanKnownVehiclePropertyId.VEHICLE_DRIVEMODE_6DCT_WET),
        )
    }

    @Test
    fun driveMode_usesSeparateReadAndWriteIds() {
        assertEquals(
            289_412_123,
            FirmwareVehicleJsonMapper.resolveReadPropertyId(MbCanKnownVehiclePropertyId.VEHICLE_DRIVEMODE),
        )
        assertEquals(
            289_412_695,
            FirmwareVehicleJsonMapper.resolveWritePropertyId(MbCanKnownVehiclePropertyId.VEHICLE_DRIVEMODE),
        )
    }

    @Test
    fun systemReboot_hasNoExplicitVhalMap() {
        // Stock A10 uses PowerManager.reboot(), not a VHAL property for eSYSTEM_REBOOT(74).
        assertNull(
            FirmwareVehicleJsonMapper.resolveWritePropertyId(MbCanKnownVehiclePropertyId.SYSTEM_REBOOT),
        )
        assertNull(
            FirmwareVehicleJsonMapper.resolveReadPropertyId(MbCanKnownVehiclePropertyId.SYSTEM_REBOOT),
        )
    }

    @Test
    fun speedLimiter_hasNoExplicitVhalMap_unsupportedOnDashing() {
        assertNull(
            FirmwareVehicleJsonMapper.resolveWritePropertyId(
                MbCanKnownVehiclePropertyId.VEHICLE_SPEEDLIMIT_SWITCH,
            ),
        )
        assertNull(
            FirmwareVehicleJsonMapper.resolveReadPropertyId(
                MbCanKnownVehiclePropertyId.VEHICLE_SPEEDLIMIT_SWITCH,
            ),
        )
        assertNull(
            FirmwareVehicleJsonMapper.resolveWritePropertyId(
                MbCanKnownVehiclePropertyId.VEHICLE_SPEEDLIMIT_VALUESET,
            ),
        )
        assertNull(
            FirmwareVehicleJsonMapper.resolveReadPropertyId(
                MbCanKnownVehiclePropertyId.VEHICLE_SPEEDLIMIT_VALUESET,
            ),
        )
    }

    @Test
    fun mirrorFold_resolvesWriteId() {
        assertEquals(
            289_412_705,
            FirmwareVehicleJsonMapper.resolveWritePropertyId(MbCanKnownVehiclePropertyId.MIRROR_FOLD_SWITCH),
        )
    }

    @Test
    fun icmBrightness_resolvesCertifiedReadAndWriteIds() {
        assertEquals(
            289_415_087,
            FirmwareVehicleJsonMapper.resolveReadPropertyId(MbCanKnownVehiclePropertyId.ICM_BRIGHTNESS_MANUAL),
        )
        assertEquals(
            289_415_087,
            FirmwareVehicleJsonMapper.resolveWritePropertyId(MbCanKnownVehiclePropertyId.ICM_BRIGHTNESS_MANUAL),
        )
        assertEquals(
            289_415_088,
            FirmwareVehicleJsonMapper.resolveReadPropertyId(MbCanKnownVehiclePropertyId.ICM_BRIGHTNESS_MODE),
        )
        assertEquals(
            289_415_088,
            FirmwareVehicleJsonMapper.resolveWritePropertyId(MbCanKnownVehiclePropertyId.ICM_BRIGHTNESS_MODE),
        )
    }

    @Test
    fun parkingRadarAndDistanceWarning_useDistinctStockWriteIds() {
        assertEquals(
            289_415_942,
            FirmwareVehicleJsonMapper.resolveWritePropertyId(MbCanKnownVehiclePropertyId.PARKING_RADAR_SWITCH),
        )
        assertEquals(
            289_415_940,
            FirmwareVehicleJsonMapper.resolveWritePropertyId(MbCanKnownVehiclePropertyId.SAFE_DISTANCE_WARNING),
        )
    }

    @Test
    fun accTimeGapAndLdwSwitch_resolveStockVhalIds() {
        assertEquals(
            289_415_687,
            FirmwareVehicleJsonMapper.resolveReadPropertyId(MbCanKnownVehiclePropertyId.ACC_TIME_GAP_SET),
        )
        assertEquals(
            289_415_938,
            FirmwareVehicleJsonMapper.resolveWritePropertyId(MbCanKnownVehiclePropertyId.ACC_TIME_GAP_SET),
        )
        assertEquals(
            289_415_717,
            FirmwareVehicleJsonMapper.resolveReadPropertyId(MbCanKnownVehiclePropertyId.LDW_SWITCH),
        )
        assertEquals(
            289_415_056,
            FirmwareVehicleJsonMapper.resolveWritePropertyId(MbCanKnownVehiclePropertyId.LDW_SWITCH),
        )
    }

    @Test
    fun ambientLight_resolveStockCarAmbientLightFragmentIds() {
        fun pair(read: Int, write: Int, logical: Int) {
            assertEquals(read, FirmwareVehicleJsonMapper.resolveReadPropertyId(logical))
            assertEquals(write, FirmwareVehicleJsonMapper.resolveWritePropertyId(logical))
        }
        pair(289_412_159, 289_412_624, MbCanOemVehiclePropertyId.ATMO_LIGHT_BRIGHT)
        pair(289_412_161, 289_412_626, MbCanOemVehiclePropertyId.BRIGHTNESS)
        pair(289_412_160, 289_412_625, MbCanOemVehiclePropertyId.ATMO_LIGHT_COLOR)
        pair(289_412_158, 289_412_623, MbCanOemVehiclePropertyId.STATIC_EFFECT)
        pair(289_412_156, 289_412_627, MbCanOemVehiclePropertyId.SET_64COLOUR)
        pair(289_412_168, 289_412_620, MbCanOemVehiclePropertyId.MUSICAL_RHYTHM)
        pair(289_412_167, 289_412_619, MbCanOemVehiclePropertyId.ATMO_LIGHT_ASSOCIATE_DRIVING_MODE)
        pair(289_412_166, 289_412_618, MbCanOemVehiclePropertyId.WELCOME_LAMP)
    }

    @Test
    fun ambientLight_breathingLampIsA9Only() {
        assertNull(FirmwareVehicleJsonMapper.peekExplicitReadPropertyId(MbCanOemVehiclePropertyId.BREATHING_LAMP))
        assertNull(FirmwareVehicleJsonMapper.peekExplicitWritePropertyId(MbCanOemVehiclePropertyId.BREATHING_LAMP))
    }
}
