package vad.dashing.tbox.mbcan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Stock A9 `LightFragment` / A10 `CarAmbientLightFragment` value tables (OEM CFG ordinals). */
class AmbientLightCommandRegistryTest {

    private fun allowed(propertyId: Int): Set<Int> =
        (MbCanCommandRegistry.get(propertyId)!!.policy as MbCanCommandPolicy.SetExact).allowedValues

    @Test
    fun ids_areTheOemOrdinals() {
        assertEquals(26, MbCanOemVehiclePropertyId.ATMO_LIGHT_BRIGHT)
        assertEquals(27, MbCanOemVehiclePropertyId.BRIGHTNESS)
        assertEquals(28, MbCanOemVehiclePropertyId.ATMO_LIGHT_COLOR)
        assertEquals(29, MbCanOemVehiclePropertyId.BREATHING_LAMP)
        assertEquals(30, MbCanOemVehiclePropertyId.MUSICAL_RHYTHM)
        assertEquals(31, MbCanOemVehiclePropertyId.ATMO_LIGHT_ASSOCIATE_DRIVING_MODE)
        assertEquals(32, MbCanOemVehiclePropertyId.WELCOME_LAMP)
        assertEquals(168, MbCanOemVehiclePropertyId.SET_64COLOUR)
        assertEquals(169, MbCanOemVehiclePropertyId.STATIC_EFFECT)
    }

    @Test
    fun mode_acceptsOffOnForce() {
        assertEquals(setOf(0, 1, 2), allowed(MbCanOemVehiclePropertyId.ATMO_LIGHT_BRIGHT))
    }

    @Test
    fun brightness_acceptsSeekbarLevels() {
        assertEquals((1..5).toSet(), allowed(MbCanOemVehiclePropertyId.BRIGHTNESS))
    }

    @Test
    fun color_acceptsEightAtmoLightColours() {
        assertEquals((1..8).toSet(), allowed(MbCanOemVehiclePropertyId.ATMO_LIGHT_COLOR))
    }

    @Test
    fun staticEffect_acceptsOffMonoMulti() {
        assertEquals(setOf(0, 1, 3), allowed(MbCanOemVehiclePropertyId.STATIC_EFFECT))
    }

    @Test
    fun colour64_acceptsRange() {
        assertEquals((0..63).toSet(), allowed(MbCanOemVehiclePropertyId.SET_64COLOUR))
    }

    @Test
    fun binarySwitches_acceptZeroAndOne() {
        listOf(
            MbCanOemVehiclePropertyId.MUSICAL_RHYTHM,
            MbCanOemVehiclePropertyId.ATMO_LIGHT_ASSOCIATE_DRIVING_MODE,
            MbCanOemVehiclePropertyId.BREATHING_LAMP,
            MbCanOemVehiclePropertyId.WELCOME_LAMP,
        ).forEach { assertEquals(setOf(0, 1), allowed(it)) }
    }

    @Test
    fun everyAmbientSpecRefreshesTheSharedAmbientSignal() {
        assertTrue(MbCanSignal.AmbientLight.subscribeDataTypes.contains("eMBCAN_CFG_VEHICLE"))
        listOf(
            MbCanOemVehiclePropertyId.ATMO_LIGHT_BRIGHT,
            MbCanOemVehiclePropertyId.BRIGHTNESS,
            MbCanOemVehiclePropertyId.ATMO_LIGHT_COLOR,
            MbCanOemVehiclePropertyId.STATIC_EFFECT,
            MbCanOemVehiclePropertyId.SET_64COLOUR,
            MbCanOemVehiclePropertyId.MUSICAL_RHYTHM,
            MbCanOemVehiclePropertyId.ATMO_LIGHT_ASSOCIATE_DRIVING_MODE,
            MbCanOemVehiclePropertyId.BREATHING_LAMP,
            MbCanOemVehiclePropertyId.WELCOME_LAMP,
        ).forEach { id ->
            assertEquals("refreshSignal for $id", MbCanSignal.AmbientLight, MbCanCommandRegistry.get(id)!!.refreshSignal)
            assertFalse("ambient ids are not VHAL binary toggles", VhalBinaryToggleCodec.isVhalBinaryToggleProperty(id))
        }
    }

    @Test
    fun decode_filtersOutOfRangeAndKeepsNull() {
        assertEquals(2, AmbientLightDomain.decode(MbCanOemVehiclePropertyId.ATMO_LIGHT_BRIGHT, 2))
        assertNull(AmbientLightDomain.decode(MbCanOemVehiclePropertyId.ATMO_LIGHT_BRIGHT, 3))
        assertEquals(5, AmbientLightDomain.decode(MbCanOemVehiclePropertyId.BRIGHTNESS, 5))
        assertNull(AmbientLightDomain.decode(MbCanOemVehiclePropertyId.BRIGHTNESS, 0))
        assertEquals(8, AmbientLightDomain.decode(MbCanOemVehiclePropertyId.ATMO_LIGHT_COLOR, 8))
        assertNull(AmbientLightDomain.decode(MbCanOemVehiclePropertyId.ATMO_LIGHT_COLOR, 9))
        assertEquals(3, AmbientLightDomain.decode(MbCanOemVehiclePropertyId.STATIC_EFFECT, 3))
        assertNull(AmbientLightDomain.decode(MbCanOemVehiclePropertyId.STATIC_EFFECT, 2))
        assertEquals(63, AmbientLightDomain.decode(MbCanOemVehiclePropertyId.SET_64COLOUR, 63))
        assertNull(AmbientLightDomain.decode(MbCanOemVehiclePropertyId.SET_64COLOUR, 64))
        assertEquals(1, AmbientLightDomain.decode(MbCanOemVehiclePropertyId.WELCOME_LAMP, 1))
        assertNull(AmbientLightDomain.decode(MbCanOemVehiclePropertyId.WELCOME_LAMP, 2))
        assertNull(AmbientLightDomain.decode(MbCanOemVehiclePropertyId.WELCOME_LAMP, null))
        assertNull(AmbientLightDomain.decode(MbCanKnownVehiclePropertyId.HUD_SWITCH, 1))
    }
}
