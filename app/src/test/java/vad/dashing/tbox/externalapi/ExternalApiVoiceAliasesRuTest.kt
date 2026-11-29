package vad.dashing.tbox.externalapi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import vad.dashing.tbox.automation.AutomationBuiltinActionType
import vad.dashing.tbox.automation.AutomationCanBus
import vad.dashing.tbox.automation.AutomationSignalCatalog
import vad.dashing.tbox.automation.AutomationSignalId
import vad.dashing.tbox.mbcan.MbCanKnownVehiclePropertyId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class ExternalApiVoiceAliasesRuTest {
    @Test
    fun everyCatalogSignal_hasAtLeastOneAlias() {
        AutomationSignalCatalog.entries.forEach { descriptor ->
            val aliases = ExternalApiVoiceAliasesRu.forSignal(descriptor.id, descriptor.label)
            assertTrue(
                "signal ${descriptor.id.storageKey} must have voiceAliasesRu",
                aliases.isNotEmpty(),
            )
        }
    }

    @Test
    fun outsideTemperature_includesSpokenPhrases() {
        val aliases = ExternalApiVoiceAliasesRu.forSignal(
            AutomationSignalId.OUTSIDE_TEMPERATURE,
            "Температура снаружи",
        )
        assertTrue(aliases.contains("температура снаружи"))
        assertTrue(aliases.contains("сколько градусов на улице"))
        assertTrue(aliases.contains("на улице"))
    }

    @Test
    fun mediaPlay_includesSpokenPhrases() {
        val aliases = ExternalApiVoiceAliasesRu.forBuiltin(AutomationBuiltinActionType.MEDIA_PLAY)
        assertTrue(aliases.contains("воспроизведение"))
        assertTrue(aliases.contains("играй"))
    }

    @Test
    fun hvacPowerCan_includesClimatePhrases() {
        val aliases = ExternalApiVoiceAliasesRu.forCanCommand(
            AutomationCanBus.VEHICLE,
            MbCanKnownVehiclePropertyId.HVAC_POWER,
            "Управление кондиционером",
        )
        assertTrue(aliases.contains("кондиционер"))
        assertTrue(aliases.contains("включи климат"))
    }

    @Test
    fun fuelAndRange_includeSpokenQuestions() {
        val fuel = ExternalApiVoiceAliasesRu.forSignal(
            AutomationSignalId.FUEL_LEVEL_PERCENT,
            "Уровень топлива",
        )
        assertTrue(fuel.contains("сколько бензина"))
        val range = ExternalApiVoiceAliasesRu.forSignal(
            AutomationSignalId.DISTANCE_TO_EMPTY_KM,
            "Запас хода",
        )
        assertTrue(range.contains("запас хода"))
        assertTrue(range.contains("сколько ещё проеду"))
    }

    @Test
    fun doorAndPressure_haveSpokenExtras() {
        val door = ExternalApiVoiceAliasesRu.forSignal(
            AutomationSignalId.DOOR_FRONT_LEFT,
            "Дверь водителя",
        )
        assertTrue(door.contains("дверь водителя"))
        val pressure = ExternalApiVoiceAliasesRu.forSignal(
            AutomationSignalId.FRONT_LEFT_WHEEL_PRESSURE,
            "Давление ЛП",
        )
        assertTrue(pressure.contains("давление левое переднее"))
    }

    @Test
    fun delay_doesNotUsePauseAlias() {
        val aliases = ExternalApiVoiceAliasesRu.forGenericAction("delay")
        assertFalse(aliases.contains("пауза"))
        assertTrue(aliases.contains("задержка"))
    }

    @Test
    fun mediaPlayPause_keepsPauseAlias() {
        val aliases = ExternalApiVoiceAliasesRu.forBuiltin(AutomationBuiltinActionType.MEDIA_PLAY_PAUSE)
        assertTrue(aliases.contains("пауза"))
        assertTrue(aliases.contains("выключи музыку"))
    }

    @Test
    fun seatWindowAndDrive_matchSpokenForms() {
        val seat = ExternalApiVoiceAliasesRu.forCanCommand(
            AutomationCanBus.VEHICLE,
            MbCanKnownVehiclePropertyId.FRONT_LEFT_SEAT_HEAT_VENT_SWITCH,
            "Левое переднее сиденье",
        )
        assertTrue(seat.contains("подогрев сиденья"))
        assertTrue(seat.contains("вентиляция сиденья"))
        val passenger = ExternalApiVoiceAliasesRu.forCanCommand(
            AutomationCanBus.VEHICLE,
            MbCanKnownVehiclePropertyId.FRONT_RIGHT_SEAT_HEAT_VENT_SWITCH,
            "Правое переднее сиденье",
        )
        assertTrue(passenger.contains("обогрев сиденья пассажира"))
        assertTrue(passenger.contains("подогрев правого сиденья"))
        assertFalse(passenger.contains("подогрев сиденья"))
        val rearLeft = ExternalApiVoiceAliasesRu.forCanCommand(
            AutomationCanBus.VEHICLE,
            MbCanKnownVehiclePropertyId.REAR_LEFT_SEAT_HEAT_SWITCH,
            "Левое заднее сиденье",
        )
        assertTrue(rearLeft.contains("подогрев левого заднего сиденья"))
        assertFalse(rearLeft.contains("подогрев сиденья"))
        val steer = ExternalApiVoiceAliasesRu.forSignal(
            AutomationSignalId.STEERING_WHEEL_HEAT,
            "Обогрев руля",
        )
        assertTrue(steer.contains("подогрев руля"))
        val window = ExternalApiVoiceAliasesRu.forCanCommand(
            AutomationCanBus.VEHICLE,
            MbCanKnownVehiclePropertyId.WINDOW_FL_POS,
            "Стекло переднее левое",
        )
        assertTrue(window.contains("окно водителя"))
        assertTrue(window.contains("стекло переднее левое"))
        val drive = ExternalApiVoiceAliasesRu.forCanCommand(
            AutomationCanBus.VEHICLE,
            MbCanKnownVehiclePropertyId.VEHICLE_DRIVEMODE,
            "Режим движения",
        )
        assertTrue(drive.contains("спорт"))
        assertTrue(drive.contains("режим снег"))
    }

    @Test
    fun aliases_areLowercaseNormalized() {
        val aliases = ExternalApiVoiceAliasesRu.forSignal(
            AutomationSignalId.CAR_SPEED,
            "Скорость автомобиля",
        )
        assertFalse(aliases.any { it != it.lowercase() })
        assertEquals(aliases, aliases.distinct())
    }
}
