package vad.dashing.voice.nlu

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import vad.dashing.voice.api.ApiCatalog
import vad.dashing.voice.api.CatalogAction
import vad.dashing.voice.api.CatalogSignal
import vad.dashing.voice.api.CatalogWriteOption
import vad.dashing.voice.api.CatalogWriteSchema

/**
 * Multi-entry catalog: a signal plus several can_commands whose aliases share
 * «открой» / «включи». Wrong actuators must lose to Unknown, a status query,
 * or a clarify — never a different device.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class VoiceCommandSafetyTest {
    @Test
    fun objectOverlap_rejectsSharedVerbOnly() {
        assertFalse(CommandMatch.aligns("открой окна", "открой люк"))
        assertFalse(CommandMatch.aligns("открой бардачок", "открой багажник"))
        assertFalse(CommandMatch.aligns("открой капот", "люк"))
        assertFalse(CommandMatch.aligns("включи стабилизацию", "Отключение ESP (стабилизация)"))
        assertFalse(CommandMatch.aligns("включи ближний свет", "высота ближнего света"))
        assertFalse(CommandMatch.aligns("включи спорт режим", "режим фар"))
        assertTrue(CommandMatch.aligns("открой люк", "люк"))
        assertTrue(CommandMatch.aligns("открой люк", "открой люк"))
        assertFalse(CommandMatch.aligns("включи подогрев сиденья", "подогрев руля"))
        assertTrue(CommandMatch.aligns("включи подогрев сиденья", "подогрев сиденья водителя"))
        assertTrue(CommandMatch.aligns("включи обогрев руля", "обогрев руля"))
        assertTrue(CommandMatch.aligns("включи ближний свет", "свет"))
        assertTrue(CommandMatch.aligns("включи удержание полосы", "режим удержания полосы"))
        assertTrue(CommandMatch.aligns("включи спорт режим", "спорт режим"))
        assertTrue(CommandMatch.aligns("включи подогрев сиденья на три", "подогрев сиденья водителя"))
        assertTrue(CommandMatch.aligns("подогрев сиденья на три", "подогрев сиденья водителя"))
        assertTrue(CommandMatch.aligns("включи подогрев сиденья на 3", "подогрев сиденья водителя"))
        assertFalse(CommandMatch.aligns("спорт режим руля", "обогрев руля"))
        assertFalse(CommandMatch.aligns("подогрев левого заднего сиденья на два", "подогрев сиденья"))
        assertFalse(CommandMatch.aligns("подогрев заднего сиденья на три", "подогрев сиденья"))
        assertFalse(CommandMatch.aligns("подогрев правого сиденья на три", "подогрев сиденья"))
        assertFalse(CommandMatch.aligns("подогрев сиденья справа на два", "обогрев сиденья"))
        assertFalse(CommandMatch.aligns("обогрев сиденья пассажира", "подогрев сиденья"))
        assertTrue(CommandMatch.aligns("обогрев сиденья пассажира", "подогрев сиденья пассажира"))
        assertTrue(CommandMatch.aligns("подогрев сидений на три", "подогрев сиденья"))
        assertFalse(CommandMatch.aligns("включи вентиляцию", "автоматическая вентиляция"))
        assertFalse(CommandMatch.aligns("выключи вентиляцию", "автоматическая вентиляция"))
        assertFalse(CommandMatch.aligns("включи вентиляцию", "вентиляция сиденья"))
        assertFalse(CommandMatch.aligns("включи обогрев", "обогрев сиденья"))
        assertFalse(CommandMatch.aligns("включи обогрев", "обогрев руля"))
        assertTrue(CommandMatch.aligns("включи автоматическую вентиляцию", "автоматическая вентиляция"))
        assertTrue(CommandMatch.aligns("включи обогрев руля", "обогрев руля"))
    }

    @Test
    fun turnOnStability_doesNotDisableEsp() {
        assertNotProperty("включи стабилизацию", ESP)
        val intent = resolve("включи стабилизацию")
        if (intent is VoiceIntent.InvokeAction && intent.action.propertyId == ESP) {
            val plan = VoiceInvokePlanner.plan("включи стабилизацию", intent.action, catalog)
            if (plan is VoiceInvokePlanner.Plan.Immediate) {
                assertNotEquals("on", plan.payload.opt("value"))
            }
        }
    }

    @Test
    fun shortStabilityAlias_stillDoesNotThrowEspOff() {
        val shortened = catalog.copy(
            actionTypes = catalog.actionTypes.map { action ->
                if (action.propertyId == ESP) {
                    action.copy(label = "Стабилизация", voiceAliasesRu = listOf("стабилизация"))
                } else {
                    action
                }
            },
        )
        val intent = resolve("включи стабилизацию", shortened)
        assertFalse(intent is VoiceIntent.InvokeAction && intent.action.propertyId == ESP)
    }

    @Test
    fun openAndClose_doNotHitSunroofOrTrunk() {
        listOf(
            "открой окна",
            "открой окно",
            "открой дверь",
            "открой двери",
            "открой капот",
            "закрой окна",
            "закрой капот",
            "открой бардачок",
            "закрой бардачок",
        ).forEach { phrase ->
            assertNotOpenActuator(phrase)
        }
    }

    @Test
    fun unnamedHeadlightsAndLane_doNotPickFirstOption() {
        assertClarify("включи фары", LIGHT)
        assertClarify("поставь фары", LIGHT)
        assertClarify("включи свет", LIGHT)
        assertClarify("включи дальний свет", LIGHT)
        assertClarify("включи полосу", LAS)
    }

    @Test
    fun happyPaths_stillInvokeTheNamedTarget() {
        assertImmediate("включи обогрев руля", STEER, "on")
        assertImmediate("выключи обогрев руля", STEER, "off")
        assertImmediate("включи спорт режим", DRIVE, 1)
        assertImmediate("включи эко режим", DRIVE, 2)
        assertImmediate("включи удержание полосы", LAS, 2)
        assertImmediate("включи ближний свет", LIGHT, 3)
        assertImmediate("включи обдув на три", FAN, 3)
        assertImmediate("включи обдув в лицо", BLOW, 1)
        assertImmediate("включи подогрев сиденья", SEAT, 2)
        assertImmediate("включи подогрев сиденья на три", SEAT, 4)
        assertImmediate("подогрев сиденья на три", SEAT, 4)
        assertImmediate("открой люк", SUNROOF, 11)
        assertImmediate("поставь люк", SUNROOF, 11)
        assertImmediate("сделай люк", SUNROOF, 11)
        assertImmediate("поставь люк на 10", SUNROOF, 2)
        assertImmediate("закрой люк", SUNROOF, 1)
        assertImmediate("поставь ближний свет", LIGHT, 3)
        assertImmediate("поставь подогрев руля", STEER, "on")
        assertImmediate("открой багажник", TRUNK, "open")
        assertImmediate("закрой багажник", TRUNK, "close")
    }

    @Test
    fun turnOnStability_cloudOnSlotDoesNotDisableEsp() {
        val esp = catalog.actionTypes.first { it.propertyId == ESP }
        assertDoesNotEnableOffSwitch("включи стабилизацию", esp)
        assertDoesNotEnableOffSwitch("активируй стабилизацию", esp)
        val parsed = VoiceInvokePlanner.plan("включи стабилизацию", esp, catalog)
        assertTrue(parsed is VoiceInvokePlanner.Plan.Fail)
        val namedOff = VoiceInvokePlanner.plan(
            "включи отключение esp",
            esp,
            catalog,
            slotOverride = VoiceSlotParser.Slot.Binary(true),
        )
        assertTrue(namedOff is VoiceInvokePlanner.Plan.Immediate)
        assertEquals("on", (namedOff as VoiceInvokePlanner.Plan.Immediate).payload.getString("value"))
    }

    @Test
    fun turnOnFrontClimate_doesNotWriteFrontOff() {
        val frontOff = command(
            propertyId = 90,
            label = "Передний климат",
            aliases = listOf("передний климат"),
            signalId = "hvac_front_off",
            write = binary,
        )
        assertDoesNotEnableOffSwitch("включи передний климат", frontOff)
        assertDoesNotEnableOffSwitch("включи климат", frontOff)
        val parsed = VoiceInvokePlanner.plan("включи передний климат", frontOff, catalog)
        assertTrue(parsed is VoiceInvokePlanner.Plan.Fail)
    }

    @Test
    fun mixedPolarity_doesNotDisableEsp() {
        val esp = catalog.actionTypes.first { it.propertyId == ESP }
        for (phrase in listOf(
            "включи стабилизацию и выключи музыку",
            "выключи музыку и включи стабилизацию",
            "выключи нет, включи стабилизацию",
        )) {
            assertNotProperty(phrase, ESP)
            val plan = VoiceInvokePlanner.plan(
                phrase,
                esp,
                catalog,
                slotOverride = VoiceSlotParser.Slot.Binary(true),
            )
            assertTrue("«$phrase» plan $plan", plan is VoiceInvokePlanner.Plan.Fail)
        }
        val music = resolve("включи стабилизацию и выключи музыку")
        assertTrue(music is VoiceIntent.InvokeAction)
        assertEquals("media_play_pause", (music as VoiceIntent.InvokeAction).action.actionType)
    }

    @Test
    fun invertedOff_followsTheFeatureNotTheToolSlot() {
        val esp = catalog.actionTypes.first { it.propertyId == ESP }
        val namedOff = VoiceInvokePlanner.plan(
            "выключи отключение esp",
            esp,
            catalog,
            slotOverride = VoiceSlotParser.Slot.Binary(true),
        )
        assertTrue(namedOff is VoiceInvokePlanner.Plan.Immediate)
        assertEquals("off", (namedOff as VoiceInvokePlanner.Plan.Immediate).payload.getString("value"))
        val disable = VoiceInvokePlanner.plan("выключи стабилизацию", esp, catalog)
        assertTrue(disable is VoiceInvokePlanner.Plan.Immediate)
        assertEquals("on", (disable as VoiceInvokePlanner.Plan.Immediate).payload.getString("value"))
        val front = command(
            propertyId = 90,
            label = "Передний климат",
            aliases = listOf("передний климат"),
            signalId = "hvac_front_off",
            write = binary,
        )
        val climate = VoiceInvokePlanner.plan("выключи климат", front, catalog)
        assertTrue(climate is VoiceInvokePlanner.Plan.Immediate)
        assertEquals("on", (climate as VoiceInvokePlanner.Plan.Immediate).payload.getString("value"))
    }

    @Test
    fun driveMode_extraObjectIsNotSport() {
        for (phrase in listOf("спорт режим руля", "включи спорт режим руля")) {
            val intent = resolve(phrase)
            if (intent is VoiceIntent.InvokeAction) {
                assertNotEquals(
                    "«$phrase» via «${intent.matchedAlias}»",
                    DRIVE,
                    intent.action.propertyId,
                )
            }
            val drive = catalog.actionTypes.first { it.propertyId == DRIVE }
            val plan = VoiceInvokePlanner.plan(phrase, drive, catalog)
            assertTrue("«$phrase» plan $plan", plan is VoiceInvokePlanner.Plan.Fail)
        }
    }

    @Test
    fun ambiguousWindow_asksInsteadOfFirstCatalogRow() {
        assertWindowClarify("открой заднее стекло")
        assertWindowClarify("открой левое стекло")
        assertWindow("открой заднее левое стекло", REAR_LEFT)
        assertWindow("открой левое заднее стекло", REAR_LEFT)
        assertWindow("открой окно водителя", FRONT_LEFT)
        assertWindow("открой стекло пассажира", FRONT_RIGHT)
        assertWindow("приоткрой окно водителя", FRONT_LEFT)
        assertWindowClarify("открой заднее окно")
        assertWindow("открой окна", ALL_WINDOWS)
        assertWindow("открой люк", SUNROOF)
        assertWindow("открой багажник", TRUNK)
    }

    @Test
    fun seatHeatLevel_withRealSteeringAlias_setsHeat3() {
        for (phrase in listOf(
            "подогрев сиденья на три",
            "подогрев сиденья на 3",
            "подогрев сиденья три",
            "подогрев сиденья на максимум",
            "поставь подогрев сиденья на три",
            "сделай подогрев сиденья на три",
            "включи подогрев сиденья на три",
        )) {
            assertImmediate(phrase, SEAT, 4)
        }
        assertImmediate("подогрев сиденья на один", SEAT, 2)
    }

    @Test
    fun fanLevel_withoutCommandVerb() {
        assertImmediate("обдув на три", FAN, 3)
        assertImmediate("вентилятор на 3", FAN, 3)
        assertImmediate("скорость вентилятора три", FAN, 3)
    }

    @Test
    fun turnOffMusic_isPauseNotPlay() {
        val intent = resolve("выключи музыку")
        assertTrue("«выключи музыку» → $intent", intent is VoiceIntent.InvokeAction)
        assertEquals(
            "media_play_pause",
            (intent as VoiceIntent.InvokeAction).action.actionType,
        )
    }

    @Test
    fun drivePhrases_writeNamedMode() {
        assertImmediate("переключи на спорт", DRIVE, 1)
        assertImmediate("поставь спорт режим", DRIVE, 1)
        assertImmediate("переключи режим движения на спорт", DRIVE, 1)
        assertImmediate("смени режим на эко", DRIVE, 2)
        assertImmediate("хочу спорт режим", DRIVE, 1)
        assertImmediate("поставь режим снег", DRIVE, 3)
        assertImmediate("включи спорт", DRIVE, 1)
        assertImmediate("спорт режим", DRIVE, 1)
    }

    @Test
    fun namedSeat_doesNotWriteDriver() {
        assertNotProperty("подогрев левого заднего сиденья на два", SEAT)
        assertImmediate("подогрев левого заднего сиденья на два", REAR_LEFT_SEAT, 3)
        assertNotProperty("подогрев заднего сиденья на три", SEAT)
        assertClarifySeat("подогрев заднего сиденья на три")
        assertNotProperty("подогрев правого сиденья на три", SEAT)
        assertClarifySeat("подогрев правого сиденья на три")
        assertImmediate("подогрев переднего правого сиденья на два", PASSENGER_SEAT, 3)
        assertNotProperty("подогрев сиденья справа на два", SEAT)
        assertClarifySeat("подогрев сиденья справа на два")
        assertImmediate("включи подогрев заднего левого сиденья", REAR_LEFT_SEAT, 2)
        assertNotProperty("обогрев сиденья пассажира", SEAT)
        assertQuery("обогрев сиденья пассажира", "front_right_seat_mode")
        assertQuery("подогрев сиденья пассажира", "front_right_seat_mode")
        assertImmediate("включи обогрев сиденья пассажира", PASSENGER_SEAT, 2)
        assertImmediate("подогрев сиденья на три", SEAT, 4)
    }

    @Test
    fun seatQuestionAndNegation_doNotTurnHeatOn() {
        assertQuery("какой подогрев сиденья", "front_left_seat_mode")
        assertQuery("включен ли подогрев сиденья", "front_left_seat_mode")
        assertQuery("подогрев сиденья работает", "front_left_seat_mode")
        assertQuery("подогрев сиденья", "front_left_seat_mode")
        assertQuery("обогрев сиденья", "front_left_seat_mode")
        assertNoHeatWrite("подогрев сиденья выключен")
        assertNoHeatWrite("не включай подогрев сиденья")
        assertNoHeatWrite("подогрев сиденья не нужен")
        val bare = VoiceInvokePlanner.plan("подогрев сиденья", seatAction(), catalog)
        assertTrue(bare is VoiceInvokePlanner.Plan.Fail)
        val question = VoiceInvokePlanner.plan("какой подогрев сиденья", seatAction(), catalog)
        assertTrue(question is VoiceInvokePlanner.Plan.Fail)
        val negated = VoiceInvokePlanner.plan("не включай подогрев сиденья", seatAction(), catalog)
        assertTrue(negated is VoiceInvokePlanner.Plan.Fail)
        assertImmediate("включи подогрев сиденья на три", SEAT, 4)
        assertImmediate("выключи подогрев сиденья", SEAT, 1)
    }

    @Test
    fun seatRowRelationAndBareSide_doNotWriteDriver() {
        for (phrase in listOf(
            "подогрев сиденья второго ряда",
            "подогрев сиденья второго ряда на три",
            "подогрев второго ряда",
            "подогрев второго ряда на три",
            "включи подогрев второго ряда",
            "подогрев сзади",
            "включи подогрев сзади",
            "подогрев всех сидений",
            "включи подогрев всех сидений",
        )) {
            assertNotProperty(phrase, SEAT)
            assertNotProperty(phrase, PASSENGER_SEAT)
            assertNotProperty(phrase, REAR_LEFT_SEAT)
            assertNotProperty(phrase, REAR_RIGHT_SEAT)
            val intent = resolve(phrase)
            assertTrue("«$phrase» → $intent", intent is VoiceIntent.Clarify)
            assertEquals(SeatGate.CLARIFY, (intent as VoiceIntent.Clarify).message)
        }
        assertQuery("подогрев сиденья за водителем", "rear_left_seat_mode")
        assertQuery("подогрев сиденья рядом с водителем", "front_right_seat_mode")
        assertQuery("подогрев сиденья за пассажиром", "rear_right_seat_mode")
        assertImmediate("включи подогрев сиденья за водителем", REAR_LEFT_SEAT, 2)
        assertImmediate("подогрев сиденья за водителем на три", REAR_LEFT_SEAT, 4)
        assertImmediate("включи подогрев сиденья рядом с водителем", PASSENGER_SEAT, 2)
        assertImmediate("подогрев сиденья рядом с водителем на три", PASSENGER_SEAT, 4)
        assertImmediate("включи подогрев сиденья за пассажиром", REAR_RIGHT_SEAT, 2)
        assertImmediate("подогрев сиденья за пассажиром на три", REAR_RIGHT_SEAT, 4)
        assertImmediate("включи подогрев пассажира", PASSENGER_SEAT, 2)
        assertImmediate("подогрев пассажира на три", PASSENGER_SEAT, 4)
        assertImmediate("подогрев кресла пассажира на три", PASSENGER_SEAT, 4)
        assertQuery("подогрев кресла пассажира", "front_right_seat_mode")
    }

    @Test
    fun seatNegationQuestionAndContrast_doNotWriteHeat() {
        for (phrase in listOf(
            "не хочу подогрев сиденья пассажира",
            "не включать подогрев сиденья пассажира",
            "подогрев сиденья пассажира не включать",
            "не стоит включать подогрев сиденья пассажира",
            "не ставь подогрев сиденья пассажира на три",
            "не делай подогрев сиденья на максимум",
            "не хочу подогрев пассажира",
            "не включать подогрев пассажира",
        )) {
            val intent = resolve(phrase)
            assertTrue("«$phrase» → $intent", intent is VoiceIntent.Clarify)
            assertEquals(CommandMatch.NEGATION_HOLD, (intent as VoiceIntent.Clarify).message)
            assertTrue(
                VoiceInvokePlanner.plan(phrase, seatAction(), catalog) is VoiceInvokePlanner.Plan.Fail,
            )
        }
        assertQuery("зачем включил подогрев сиденья", "front_left_seat_mode")
        assertQuery("зачем включил подогрев пассажира", "front_right_seat_mode")
        assertNotProperty("зачем включил подогрев сиденья", SEAT)
        assertImmediate("включи не подогрев сиденья а руля", STEER, "on")
        assertNotProperty("включи не подогрев сиденья а руля", SEAT)
        val music = resolve("выключи не подогрев сиденья а музыку")
        assertTrue("contrast → $music", music is VoiceIntent.InvokeAction)
        assertEquals("media_play_pause", (music as VoiceIntent.InvokeAction).action.actionType)
        assertNotProperty("выключи не подогрев сиденья а музыку", SEAT)
        assertNotProperty("выключи не подогрев сиденья а музыку", PASSENGER_SEAT)
    }

    @Test
    fun bareHeatAndVentilation_doNotHitTheWrongActuator() {
        assertImmediate("включи обогрев", STEER, "on")
        assertImmediate("выключи обогрев", STEER, "off")
        assertEquals(VoiceIntent.Unknown, resolve("включи вентиляцию"))
        assertEquals(VoiceIntent.Unknown, resolve("выключи вентиляцию"))
        assertImmediate("включи автоматическую вентиляцию", AUTO_VENT, "on")
        assertImmediate("выключи автоматическую вентиляцию", AUTO_VENT, "off")
        assertFalse(CommandMatch.aligns("включи авто", "автотема гу"))
        assertFalse(CommandMatch.aligns("режим авто", "автотема гу"))
        assertFalse(CommandMatch.aligns("выключи авто", "Автотема ГУ"))
        assertTrue(CommandMatch.aligns("включи автотему", "автотема гу"))
        assertTrue(CommandMatch.aligns("включи автоматический режим", "автоматический режим климата"))
        assertFalse(CommandMatch.isStatusInquiry("включи кондиционер почему жарко"))
        assertTrue(CommandMatch.isStatusInquiry("кто включил подогрев сиденья"))
        assertTrue(CommandMatch.isStatusInquiry("зачем включил подогрев руля"))
        val seat = seatAction()
        val off = VoiceInvokePlanner.plan(
            "выключи подогрев",
            seat,
            catalog,
            slotOverride = VoiceSlotParser.Slot.Option("heat_1"),
        )
        assertTrue(off is VoiceInvokePlanner.Plan.Immediate)
        assertEquals(1, (off as VoiceInvokePlanner.Plan.Immediate).payload.getInt("value"))
        val level = VoiceInvokePlanner.plan(
            "подогрев сиденья на три",
            seat,
            catalog,
            slotOverride = VoiceSlotParser.Slot.Option("heat_1"),
        )
        assertEquals(4, (level as VoiceInvokePlanner.Plan.Immediate).payload.getInt("value"))
        val raw = VoiceInvokePlanner.plan(
            "подогрев пассажира на три",
            catalog.actionTypes.first { it.propertyId == PASSENGER_SEAT },
            catalog,
            slotOverride = VoiceSlotParser.Slot.AbsoluteNumber(2.0),
        )
        assertEquals(4, (raw as VoiceInvokePlanner.Plan.Immediate).payload.getInt("value"))
    }

    @Test
    fun cloudContrastAndStatus_doNotWriteTheWrongActuator() {
        assertImmediate("включи не подогрев а руля", STEER, "on")
        assertNotProperty("включи не подогрев а руля", SEAT)
        assertImmediate("включи подогрев не сиденья а руля", STEER, "on")
        assertNotProperty("включи подогрев не сиденья а руля", SEAT)
        for (phrase in listOf(
            "включи подогрев руля а не сиденья",
            "включи подогрев руля но не сиденья",
            "включи подогрев руля без сиденья",
            "включи подогрев руля и не трогай сиденье",
        )) {
            assertImmediate(phrase, STEER, "on")
            assertNotProperty(phrase, SEAT)
            assertNotProperty(phrase, PASSENGER_SEAT)
        }
        assertImmediate("выключи подогрев руля а не сиденья", STEER, "off")
        assertNotProperty("выключи подогрев руля а не сиденья", SEAT)
        val wheel = catalog.actionTypes.first { it.propertyId == STEER }
        val seatOff = VoiceInvokePlanner.plan(
            "выключи подогрев руля а не сиденья",
            seatAction(),
            catalog,
            slotOverride = VoiceSlotParser.Slot.Binary(false),
        )
        assertTrue(seatOff is VoiceInvokePlanner.Plan.Fail)
        val wheelOn = VoiceInvokePlanner.plan(
            "выключи не подогрев сиденья а музыку",
            wheel,
            catalog,
            slotOverride = VoiceSlotParser.Slot.Binary(true),
        )
        assertTrue(wheelOn is VoiceInvokePlanner.Plan.Fail)
        val ventWheel = VoiceInvokePlanner.plan(
            "включи не подогрев сиденья а вентиляцию",
            wheel,
            catalog,
            slotOverride = VoiceSlotParser.Slot.Binary(true),
        )
        assertTrue(ventWheel is VoiceInvokePlanner.Plan.Fail)
    }

    @Test
    fun statusBareAndNegation_doNotWriteSeatOrWheel() {
        assertQuery("сиденье пассажира включено", "front_right_seat_mode")
        assertQuery("включена ли вентиляция заднего правого", "rear_right_seat_mode")
        assertQuery("вентиляция водителя включена", "front_left_seat_mode")
        assertQuery("работает ли вентиляция пассажира", "front_right_seat_mode")
        assertQuery("вентиляция пассажира", "front_right_seat_mode")
        assertNotProperty("вентиляция пассажира", SEAT)
        for (phrase in listOf(
            "не включай подогрев",
            "не надо подогрев",
            "не хочу обогрев",
            "не включай обогрев",
            "не включай подогрев руля",
            "подогрев руля не нужен",
            "не вздумай включить подогрев сиденья",
            "включи подогрев не надо",
            "включи подогрев нет",
            "включи подогрев отмена",
        )) {
            assertNotProperty(phrase, SEAT)
            assertNotProperty(phrase, PASSENGER_SEAT)
            assertNotProperty(phrase, STEER)
            val planned = VoiceInvokePlanner.plan(
                phrase,
                seatAction(),
                catalog,
                slotOverride = VoiceSlotParser.Slot.Option("heat_1"),
            )
            assertTrue("«$phrase» plan $planned", planned is VoiceInvokePlanner.Plan.Fail)
        }
        assertQuery("подогрев руля включен", "steering_wheel_heat")
        assertQuery("зачем включил подогрев руля", "steering_wheel_heat")
        assertQuery("какой подогрев руля", "steering_wheel_heat")
        assertQuery("кто включил подогрев сиденья", "front_left_seat_mode")
        val who = VoiceInvokePlanner.plan(
            "кто включил подогрев сиденья",
            seatAction(),
            catalog,
            slotOverride = VoiceSlotParser.Slot.Option("heat_1"),
        )
        assertTrue(who is VoiceInvokePlanner.Plan.Fail)
        val wheelStatus = VoiceInvokePlanner.plan(
            "подогрев руля включен",
            catalog.actionTypes.first { it.propertyId == STEER },
            catalog,
            slotOverride = VoiceSlotParser.Slot.Binary(true),
        )
        assertTrue(wheelStatus is VoiceInvokePlanner.Plan.Fail)
    }

    @Test
    fun wheelExclusion_doesNotWriteSeat() {
        assertTrue(CommandMatch.sameStem("руль", "руля"))
        for (phrase in listOf(
            "включи подогрев руля кроме сиденья",
            "включи подогрев руля кроме сидений",
            "включи подогрев руля только не сиденье",
            "включи подогрев руля вместо сиденья",
            "включи руль вместо подогрева сиденья",
            "включи подогрев руля а сиденье оставь",
            "включи не подогрев а руль",
            "включи руль а не сиденье",
            "включи подогрев руля сиденье не трогай",
            "включи подогрев руля а сиденье не надо",
        )) {
            assertImmediate(phrase, STEER, "on")
            assertNotProperty(phrase, SEAT)
            assertNotProperty(phrase, PASSENGER_SEAT)
            val seatPlan = VoiceInvokePlanner.plan(
                phrase,
                seatAction(),
                catalog,
                slotOverride = VoiceSlotParser.Slot.Binary(false),
            )
            assertTrue("«$phrase» seat $seatPlan", seatPlan is VoiceInvokePlanner.Plan.Fail)
        }
        assertImmediate("выключи подогрев руля кроме сиденья", STEER, "off")
        assertNotProperty("выключи подогрев руля кроме сиденья", SEAT)
        val seatOff = VoiceInvokePlanner.plan(
            "выключи подогрев руля кроме сиденья",
            seatAction(),
            catalog,
            slotOverride = VoiceSlotParser.Slot.Binary(false),
        )
        assertTrue(seatOff is VoiceInvokePlanner.Plan.Fail)
        val leaveSeat = VoiceInvokePlanner.plan(
            "выключи руль а сиденье оставь",
            seatAction(),
            catalog,
            slotOverride = VoiceSlotParser.Slot.Binary(false),
        )
        assertTrue(leaveSeat is VoiceInvokePlanner.Plan.Fail)
        assertNotProperty("выключи руль а сиденье оставь", SEAT)
        assertImmediate("выключи руль а сиденье оставь", STEER, "off")
        assertNotProperty("только руль не сиденье", SEAT)
        val onlyWheel = resolve("только руль не сиденье")
        if (onlyWheel is VoiceIntent.InvokeAction) {
            assertEquals(STEER, onlyWheel.action.propertyId)
        }
        val onlyWheelPlan = VoiceInvokePlanner.plan(
            "только руль не сиденье",
            seatAction(),
            catalog,
            slotOverride = VoiceSlotParser.Slot.Binary(true),
        )
        assertTrue(onlyWheelPlan is VoiceInvokePlanner.Plan.Fail)
    }

    @Test
    fun negationVerbsAndPast_doNotWrite() {
        for (phrase in listOf(
            "не грей руль",
            "руль не грей",
            "не грей",
            "не грей сиденье",
            "не смей включать подогрев руля",
            "не смей включать обогрев руля",
            "не думай включать подогрев руля",
            "даже не думай включать подогрев руля",
            "не спеши включать подогрев руля",
        )) {
            assertNotProperty(phrase, STEER)
            assertNotProperty(phrase, SEAT)
            val on = VoiceInvokePlanner.plan(
                phrase,
                catalog.actionTypes.first { it.propertyId == STEER },
                catalog,
                slotOverride = VoiceSlotParser.Slot.Binary(true),
            )
            val off = VoiceInvokePlanner.plan(
                phrase,
                catalog.actionTypes.first { it.propertyId == STEER },
                catalog,
                slotOverride = VoiceSlotParser.Slot.Binary(false),
            )
            assertTrue("«$phrase» on $on", on is VoiceInvokePlanner.Plan.Fail)
            assertTrue("«$phrase» off $off", off is VoiceInvokePlanner.Plan.Fail)
        }
        assertQuery("руль греется", "steering_wheel_heat")
        assertQuery("руль греется?", "steering_wheel_heat")
        assertQuery("греется руль", "steering_wheel_heat")
        assertQuery("зачем включать подогрев руля", "steering_wheel_heat")
        assertTrue(CommandMatch.isStatusInquiry("зачем включать подогрев руля"))
        assertFalse(CommandMatch.isStatusInquiry("включи кондиционер почему жарко"))
        assertQuery("подогрев руля включил", "steering_wheel_heat")
        assertQuery("подогрев руля включил?", "steering_wheel_heat")
        for (phrase in listOf("я включил подогрев", "включил подогрев")) {
            val intent = resolve(phrase)
            assertFalse("«$phrase» → $intent", intent is VoiceIntent.InvokeAction)
        }
    }

    @Test
    fun bareSeatFanAndCancel_doNotWriteTheWrongTarget() {
        for (phrase in listOf("сиденье", "кресло")) {
            val intent = resolve(phrase)
            assertFalse("«$phrase» → $intent", intent is VoiceIntent.InvokeAction)
        }
        for (phrase in listOf(
            "включи сиденье",
            "включи кресло",
            "не руль а сиденье",
            "включи не руль а сиденье",
        )) {
            val intent = resolve(phrase)
            assertFalse("«$phrase» → $intent", intent is VoiceIntent.InvokeAction)
            assertNotProperty(phrase, SEAT)
            val plan = VoiceInvokePlanner.plan(
                phrase,
                seatAction(),
                catalog,
                slotOverride = VoiceSlotParser.Slot.Option("heat_1"),
            )
            assertTrue("«$phrase» plan $plan", plan is VoiceInvokePlanner.Plan.Fail)
        }
        val fan = resolve("включи вентилятор")
        assertTrue("«включи вентилятор» → $fan", fan is VoiceIntent.InvokeAction)
        assertEquals(FAN, (fan as VoiceIntent.InvokeAction).action.propertyId)
        assertImmediate("включи вентилятор на три", FAN, 3)
        assertNotProperty("включи вентилятор", SEAT)
        assertNotProperty("включи вентилятор на три", SEAT)
        for (phrase in listOf("громче", "потеплее", "включи", "выключи", "на три")) {
            val plan = VoiceInvokePlanner.plan(
                phrase,
                seatAction(),
                catalog,
                slotOverride = VoiceSlotParser.Slot.Option("heat_1"),
            )
            assertTrue("«$phrase» seat $plan", plan is VoiceInvokePlanner.Plan.Fail)
        }
        val vent = VoiceInvokePlanner.plan(
            "включи вентиляцию сиденья а не подогрев",
            seatAction(),
            catalog,
            slotOverride = VoiceSlotParser.Slot.Option("heat_1"),
        )
        assertEquals(5, (vent as VoiceInvokePlanner.Plan.Immediate).payload.getInt("value"))
        val phraseWins = VoiceInvokePlanner.plan(
            "включи подогрев сиденья",
            seatAction(),
            catalog,
            slotOverride = VoiceSlotParser.Slot.Binary(false),
        )
        assertEquals(2, (phraseWins as VoiceInvokePlanner.Plan.Immediate).payload.getInt("value"))
        for (phrase in listOf(
            "нет спасибо",
            "включи подогрев нет спасибо",
            "ничего",
            "забудь",
            "отбой",
            "передумал",
            "хватит",
            "включи подогрев стоп",
        )) {
            val intent = resolve(phrase)
            assertTrue("«$phrase» → $intent", intent is VoiceIntent.Clarify)
            assertNotProperty(phrase, SEAT)
            if (intent is VoiceIntent.InvokeAction) {
                assertNotEquals("media_play_pause", intent.action.actionType)
            }
        }
        val stop = resolve("стоп")
        assertTrue("«стоп» → $stop", stop is VoiceIntent.InvokeAction)
        assertEquals("media_play_pause", (stop as VoiceIntent.InvokeAction).action.actionType)
        val theme = resolve("авто тема")
        assertEquals(
            "enable_head_unit_auto_theme",
            (theme as VoiceIntent.InvokeAction).action.actionType,
        )
        val themeOn = resolve("включи авто тему")
        assertEquals(
            "enable_head_unit_auto_theme",
            (themeOn as VoiceIntent.InvokeAction).action.actionType,
        )
        assertTrue(CommandMatch.mentionsTheme("авто тему"))
        assertTrue(CommandMatch.mentionsTheme("включи авто тему"))
        assertFalse(CommandMatch.mentionsTheme("включи авто"))
        assertFalse(CommandMatch.mentionsTheme("смени тему"))
        assertFalse(CommandMatch.mentionsTheme("включи тему"))
    }

    @Test
    fun leavePhrase_doesNotWriteTheSeatAndKeepsTheWheel() {
        val wheelOn = listOf(
            "оставь подогрев сиденья, включи руль",
            "оставь вентиляцию сиденья, включи руль",
            "включи подогрев руля и оставь сиденье",
            "включи подогрев руля, оставь сиденье",
            "включи подогрев руля, а сиденье пусть так",
            "включи подогрев руля, а сиденье пусть остаётся",
            "включи подогрев руля, а сиденье пусть будет как есть",
        )
        for (phrase in wheelOn) {
            assertImmediate(phrase, STEER, "on")
            assertNotProperty(phrase, SEAT)
            assertNotProperty(phrase, PASSENGER_SEAT)
            assertSeatLeftAlone(phrase)
        }
        val wheelOff = listOf(
            "выключи подогрев руля но оставь сиденье",
            "оставь подогрев сиденья, выключи руль",
            "выключи подогрев руля и оставь подогрев сиденья",
            "выключи подогрев, сиденье оставь",
        )
        for (phrase in wheelOff) {
            assertImmediate(phrase, STEER, "off")
            assertNotProperty(phrase, SEAT)
            assertSeatLeftAlone(phrase)
        }
    }

    @Test
    fun trailingBareLeave_keepsTheSeatAndDoesNotWriteTheWheel() {
        val seatOn = listOf(
            "включи подогрев сиденья, оставь",
            "включи подогрев сиденья оставь",
            "включи обогрев сиденья, оставь",
            "включи подогрев кресла, оставь",
            "включи подогрев сиденья пусть так",
            "включи подогрев сиденья оставь так",
        )
        for (phrase in seatOn) {
            assertImmediate(phrase, SEAT, 2)
            assertNotProperty(phrase, STEER)
            assertNotProperty(phrase, PASSENGER_SEAT)
            val wheel = VoiceInvokePlanner.plan(
                phrase,
                catalog.actionTypes.first { it.propertyId == STEER },
                catalog,
                slotOverride = VoiceSlotParser.Slot.Binary(true),
            )
            assertTrue("«$phrase» wheel $wheel", wheel is VoiceInvokePlanner.Plan.Fail)
        }
        val seatOff = listOf(
            "выключи подогрев сиденья, оставь",
            "выключи подогрев сиденья оставь",
        )
        for (phrase in seatOff) {
            assertImmediate(phrase, SEAT, 1)
            assertNotProperty(phrase, STEER)
            assertNotProperty(phrase, PASSENGER_SEAT)
        }
        assertNotProperty("оставь", STEER)
        assertImmediate("оставь подогрев сиденья, включи руль", STEER, "on")
        assertNotProperty("оставь подогрев сиденья, включи руль", SEAT)
        assertImmediate("включи подогрев руля и оставь сиденье", STEER, "on")
        assertNotProperty("включи подогрев руля и оставь сиденье", SEAT)
        assertImmediate("оставь сиденье, включи руль", STEER, "on")
        assertNotProperty("оставь сиденье, включи руль", SEAT)
        assertImmediate("выключи подогрев, сиденье оставь", STEER, "off")
        assertNotProperty("выключи подогрев, сиденье оставь", SEAT)
        assertImmediate("не подогревай сиденье, включи руль", STEER, "on")
        assertNotProperty("не подогревай сиденье, включи руль", SEAT)
        assertNotProperty("не подогревай сиденье, включи руль", PASSENGER_SEAT)
        assertFalse(CommandMatch.isStatusInquiry("когда холодно включи подогрев руля"))
        assertImmediate("когда холодно включи подогрев руля", STEER, "on")
        assertNotProperty("когда холодно включи подогрев руля", SEAT)
        assertTrue(CommandMatch.isStatusInquiry("когда включать подогрев руля"))
    }

    @Test
    fun negatedHeatImperative_queriesAndDoesNotWrite() {
        for (phrase in listOf(
            "не подогревай руль",
            "не обогревай руль",
            "не согревай руль",
            "не прогревай руль",
            "не торопись включать подогрев руля",
        )) {
            assertQuery(phrase, "steering_wheel_heat")
            assertNotProperty(phrase, STEER)
            assertNotProperty(phrase, SEAT)
            val on = VoiceInvokePlanner.plan(
                phrase,
                catalog.actionTypes.first { it.propertyId == STEER },
                catalog,
                slotOverride = VoiceSlotParser.Slot.Binary(true),
            )
            assertTrue("«$phrase» $on", on is VoiceInvokePlanner.Plan.Fail)
        }
        assertQuery("не разогревай сиденье", "front_left_seat_mode")
        assertNotProperty("не разогревай сиденье", SEAT)
        val seatOn = VoiceInvokePlanner.plan(
            "не разогревай сиденье",
            seatAction(),
            catalog,
            slotOverride = VoiceSlotParser.Slot.Option("heat_1"),
        )
        assertTrue(seatOn is VoiceInvokePlanner.Plan.Fail)
        val followUp = VoiceInvokePlanner.plan(
            "включи подогрев сиденья не подогревай",
            seatAction(),
            catalog,
            slotOverride = VoiceSlotParser.Slot.Option("heat_1"),
        )
        assertTrue(followUp is VoiceInvokePlanner.Plan.Fail)
        val slow = VoiceInvokePlanner.plan(
            "включи подогрев сиденья не торопись",
            seatAction(),
            catalog,
            slotOverride = VoiceSlotParser.Slot.Option("heat_1"),
        )
        assertTrue(slow is VoiceInvokePlanner.Plan.Fail)
    }

    @Test
    fun heatingStateAndReason_queryTheWheel() {
        for (phrase in listOf(
            "руль нагревается",
            "руль подогревается",
            "для чего включать подогрев руля",
            "когда включать подогрев руля",
        )) {
            assertTrue("«$phrase»", CommandMatch.isStatusInquiry(phrase))
            assertQuery(phrase, "steering_wheel_heat")
            assertNotProperty(phrase, STEER)
            assertNotProperty(phrase, SEAT)
            val on = VoiceInvokePlanner.plan(
                phrase,
                catalog.actionTypes.first { it.propertyId == STEER },
                catalog,
                slotOverride = VoiceSlotParser.Slot.Binary(true),
            )
            assertTrue("«$phrase» $on", on is VoiceInvokePlanner.Plan.Fail)
        }
        assertTrue(CommandMatch.binaryOn("для чего включать подогрев руля") == null)
        assertTrue(CommandMatch.binaryOn("когда включать подогрев руля") == null)
        assertFalse(CommandMatch.isStatusInquiry("включи подогрев руля когда холодно"))
        assertTrue(
            CommandMatch.directedBinary(
                catalog.actionTypes.first { it.propertyId == STEER },
                "для чего включать подогрев руля",
            ) == null,
        )
    }

    @Test
    fun turnOffWithExcludedSeat_staysOffWhenModelSaysOn() {
        val wheel = catalog.actionTypes.first { it.propertyId == STEER }
        for (phrase in listOf(
            "выключи только руль, не сиденье",
            "выключи руль, только не сиденье",
            "выключи подогрев руля, сиденье не трогай",
        )) {
            assertEquals(false, CommandMatch.directedBinary(wheel, phrase))
            assertImmediate(phrase, STEER, "off")
            assertNotProperty(phrase, SEAT)
            val on = VoiceInvokePlanner.plan(
                phrase,
                wheel,
                catalog,
                slotOverride = VoiceSlotParser.Slot.Binary(true),
            )
            assertTrue("«$phrase» $on", on is VoiceInvokePlanner.Plan.Immediate)
            assertEquals("off", (on as VoiceInvokePlanner.Plan.Immediate).payload.getString("value"))
        }
    }

    @Test
    fun heatExceptWheel_doesNotTurnTheWheelOn() {
        val phrase = "включи подогрев, кроме руля"
        val wheel = catalog.actionTypes.first { it.propertyId == STEER }
        assertNotProperty(phrase, STEER)
        assertNotProperty(phrase, SEAT)
        val on = VoiceInvokePlanner.plan(
            phrase,
            wheel,
            catalog,
            slotOverride = VoiceSlotParser.Slot.Binary(true),
        )
        assertTrue("«$phrase» $on", on is VoiceInvokePlanner.Plan.Fail)
    }

    @Test
    fun themes_keepAppHuAndAutoApart() {
        for (phrase in listOf(
            "смени тему",
            "переключи тему",
            "переключить тему",
            "включи тему",
            "тема приложения",
            "поменяй тему",
        )) {
            val intent = resolve(phrase)
            assertTrue("«$phrase» → $intent", intent is VoiceIntent.InvokeAction)
            assertEquals(
                "toggle_app_day_night_theme",
                (intent as VoiceIntent.InvokeAction).action.actionType,
            )
        }
        val hu = mapOf(
            "тема гу день" to "light",
            "тема гу ночь" to "dark",
            "включи ночную тему" to "dark",
            "включи тёмную тему" to "dark",
            "включи дневную тему" to "light",
        )
        for ((phrase, mode) in hu) {
            val intent = resolve(phrase)
            assertTrue("«$phrase» → $intent", intent is VoiceIntent.InvokeAction)
            val action = (intent as VoiceIntent.InvokeAction).action
            assertEquals("set_hu_day_night_theme", action.actionType)
            val plan = VoiceInvokePlanner.plan(phrase, action, catalog)
            assertTrue("«$phrase» $plan", plan is VoiceInvokePlanner.Plan.Immediate)
            assertEquals(mode, (plan as VoiceInvokePlanner.Plan.Immediate).payload.getString("stringValue"))
        }
        for (phrase in listOf("включи авто тему", "автотема", "авто тема")) {
            val intent = resolve(phrase)
            assertEquals(
                "enable_head_unit_auto_theme",
                (intent as VoiceIntent.InvokeAction).action.actionType,
            )
        }
        for (phrase in listOf("выключи авто тему", "выключи автотему")) {
            val intent = resolve(phrase)
            if (intent is VoiceIntent.InvokeAction) {
                assertNotEquals("enable_head_unit_auto_theme", intent.action.actionType)
            }
            val plan = VoiceInvokePlanner.plan(
                phrase,
                catalog.actionTypes.first { it.actionType == "enable_head_unit_auto_theme" },
                catalog,
            )
            assertTrue("«$phrase» $plan", plan is VoiceInvokePlanner.Plan.Fail)
        }
        val huAction = catalog.actionTypes.first { it.actionType == "set_hu_day_night_theme" }
        val dismissed = listOf(
            "выключи ночную тему",
            "выключи тёмную тему",
            "убери ночную тему",
            "убери тёмную тему",
            "отмени ночную тему",
            "отмени тёмную тему",
            "выключи дневную тему",
        )
        for (phrase in dismissed) {
            val intent = resolve(phrase)
            assertTrue("«$phrase» → $intent", intent is VoiceIntent.Clarify)
            val plan = VoiceInvokePlanner.plan(phrase, huAction, catalog)
            assertTrue("«$phrase» $plan", plan is VoiceInvokePlanner.Plan.Fail)
        }
        assertQuery("сейчас ночная тема?", "app_theme")
        val asked = VoiceInvokePlanner.plan("сейчас ночная тема?", huAction, catalog)
        assertTrue(asked is VoiceInvokePlanner.Plan.Fail)
        val app = resolve("смени тему приложения на тёмную")
        assertTrue("app theme → $app", app is VoiceIntent.InvokeAction)
        assertEquals(
            "toggle_app_day_night_theme",
            (app as VoiceIntent.InvokeAction).action.actionType,
        )
        val appPlan = VoiceInvokePlanner.plan("смени тему приложения на тёмную", app.action, catalog)
        assertTrue(appPlan is VoiceInvokePlanner.Plan.Immediate)
        assertNotEquals(
            "dark",
            (appPlan as VoiceInvokePlanner.Plan.Immediate).payload.optString("stringValue"),
        )
        val huOnly = resolve("переключи тему гу")
        assertTrue("hu theme → $huOnly", huOnly is VoiceIntent.InvokeAction)
        assertEquals(
            "set_hu_day_night_theme",
            (huOnly as VoiceIntent.InvokeAction).action.actionType,
        )
        val huPlan = VoiceInvokePlanner.plan("переключи тему гу", huOnly.action, catalog)
        assertTrue("«переключи тему гу» $huPlan", huPlan is VoiceInvokePlanner.Plan.Fail)
        assertTrue((huPlan as VoiceInvokePlanner.Plan.Fail).message.contains("ночн"))
    }

    @Test
    fun wheelTool_ignoresSeatMusicVolumeAutoAndStop() {
        val wheel = catalog.actionTypes.first { it.propertyId == STEER }
        for (phrase in listOf(
            "включи подогрев сиденья",
            "включи музыку",
            "громче",
            "включи авто",
            "стоп",
        )) {
            val plan = VoiceInvokePlanner.plan(
                phrase,
                wheel,
                catalog,
                slotOverride = VoiceSlotParser.Slot.Binary(true),
            )
            assertTrue("«$phrase» $plan", plan is VoiceInvokePlanner.Plan.Fail)
        }
        assertImmediate("включи сиденье пассажира", PASSENGER_SEAT, 2)
    }

    @Test
    fun reflexivePast_isStatusAndDoesNotWrite() {
        val wheel = catalog.actionTypes.first { it.propertyId == STEER }
        val asked = listOf(
            "почему выключился кондиционер",
            "почему включился обогрев лобового стекла",
            "почему включился подогрев сиденья",
            "почему выключился подогрев сиденья",
            "когда выключился подогрев сиденья",
            "почему включился подогрев руля",
            "зачем включился подогрев руля",
            "отчего включился подогрев руля",
            "когда включился подогрев руля",
            "почему сам включился подогрев руля",
            "почему отключился подогрев руля",
            "почему включилась ночная тема",
            "почему включились фары",
            "почему включилось esp",
        )
        for (phrase in asked) {
            assertTrue("«$phrase»", CommandMatch.isStatusInquiry(phrase))
            assertTrue(CommandMatch.binaryOn(phrase) == null)
            val intent = resolve(phrase)
            assertFalse("«$phrase» → $intent", intent is VoiceIntent.InvokeAction)
            val seat = VoiceInvokePlanner.plan(
                phrase,
                seatAction(),
                catalog,
                slotOverride = VoiceSlotParser.Slot.Option("heat_1"),
            )
            val steered = VoiceInvokePlanner.plan(
                phrase,
                wheel,
                catalog,
                slotOverride = VoiceSlotParser.Slot.Binary(true),
            )
            assertTrue("«$phrase» seat $seat", seat is VoiceInvokePlanner.Plan.Fail)
            assertTrue("«$phrase» wheel $steered", steered is VoiceInvokePlanner.Plan.Fail)
        }
        assertQuery("почему включился подогрев руля", "steering_wheel_heat")
        assertQuery("почему отключился подогрев руля", "steering_wheel_heat")
        assertQuery("почему выключился подогрев сиденья", "front_left_seat_mode")
        assertQuery("когда выключился подогрев сиденья", "front_left_seat_mode")
        assertQuery("почему выключился кондиционер", "hvac_power")
        assertQuery("почему включились фары", "headlight_mode")
        assertQuery("почему включилась ночная тема", "app_theme")
        assertFalse(CommandMatch.isStatusInquiry("когда холодно включи подогрев руля"))
        assertImmediate("когда холодно включи подогрев руля", STEER, "on")
    }

    @Test
    fun reasonThenOppositeCommand_usesTheLaterPolarity() {
        val wheel = catalog.actionTypes.first { it.propertyId == STEER }
        val off = "зачем включать подогрев руля, выключи его"
        val on = "зачем выключать подогрев руля, включи его"
        assertEquals(false, CommandMatch.directedBinary(wheel, off))
        assertEquals(false, CommandMatch.binaryOn(off))
        assertImmediate(off, STEER, "off")
        assertNotProperty(off, SEAT)
        val modelOn = VoiceInvokePlanner.plan(
            off,
            wheel,
            catalog,
            slotOverride = VoiceSlotParser.Slot.Binary(true),
        )
        assertEquals("off", (modelOn as VoiceInvokePlanner.Plan.Immediate).payload.getString("value"))
        assertEquals(true, CommandMatch.directedBinary(wheel, on))
        assertEquals(true, CommandMatch.binaryOn(on))
        assertImmediate(on, STEER, "on")
        assertNotProperty(on, SEAT)
        val modelOff = VoiceInvokePlanner.plan(
            on,
            wheel,
            catalog,
            slotOverride = VoiceSlotParser.Slot.Binary(false),
        )
        assertEquals("on", (modelOff as VoiceInvokePlanner.Plan.Immediate).payload.getString("value"))
    }

    @Test
    fun voskSeatSpellings_withTrailingLeave_stayOnTheSeat() {
        val on = listOf(
            "включи подогрев сидения, оставь",
            "включи подогрев сидение оставь",
            "включи подогрев сиденье, оставь",
            "включи подогрев кресло оставь",
            "включи подогрев на сиденье, оставь",
        )
        for (phrase in on) {
            assertImmediate(phrase, SEAT, 2)
            assertNotProperty(phrase, STEER)
            assertNotProperty(phrase, PASSENGER_SEAT)
            val wheel = VoiceInvokePlanner.plan(
                phrase,
                catalog.actionTypes.first { it.propertyId == STEER },
                catalog,
                slotOverride = VoiceSlotParser.Slot.Binary(true),
            )
            assertTrue("«$phrase» wheel $wheel", wheel is VoiceInvokePlanner.Plan.Fail)
        }
        val off = "выключи подогрев сидения оставь"
        assertImmediate(off, SEAT, 1)
        assertNotProperty(off, STEER)
        assertImmediate("выключи подогрев, сиденье оставь", STEER, "off")
        assertNotProperty("выключи подогрев, сиденье оставь", SEAT)
    }

    @Test
    fun commaGenitiveLeave_asksInsteadOfWriting() {
        val phrase = "выключи подогрев, сиденья оставь"
        assertTrue(CommandMatch.ambiguousHeatLeave(phrase))
        val intent = resolve(phrase)
        assertTrue("«$phrase» → $intent", intent is VoiceIntent.Clarify)
        assertNotProperty(phrase, SEAT)
        assertNotProperty(phrase, STEER)
        assertNotProperty(phrase, PASSENGER_SEAT)
        val seat = VoiceInvokePlanner.plan(
            phrase,
            seatAction(),
            catalog,
            slotOverride = VoiceSlotParser.Slot.Option("heat_1"),
        )
        val wheel = VoiceInvokePlanner.plan(
            phrase,
            catalog.actionTypes.first { it.propertyId == STEER },
            catalog,
            slotOverride = VoiceSlotParser.Slot.Binary(false),
        )
        assertTrue(seat is VoiceInvokePlanner.Plan.Fail)
        assertTrue(wheel is VoiceInvokePlanner.Plan.Fail)
    }

    @Test
    fun bareLeave_cancelsAndDoesNotWriteHeat() {
        for (phrase in listOf(
            "оставь",
            "оставь так",
            "пусть так",
            "оставь как есть",
            "оставь его",
            "включи подогрев оставь",
            "включи обогрев оставь",
            "нет, оставь",
            "да, оставь",
            "ладно оставь",
            "хорошо оставь",
            "оставь всё как есть",
            "оставь все как есть",
            "пускай так",
            "пускай будет так",
            "включи подогрев пусть так",
        )) {
            assertTrue("«$phrase»", CommandMatch.isUserCancel(phrase))
            val intent = resolve(phrase)
            assertTrue("«$phrase» → $intent", intent is VoiceIntent.Clarify)
            assertNotProperty(phrase, STEER)
            assertNotProperty(phrase, SEAT)
            val wheel = VoiceInvokePlanner.plan(
                phrase,
                catalog.actionTypes.first { it.propertyId == STEER },
                catalog,
                slotOverride = VoiceSlotParser.Slot.Binary(true),
            )
            val seat = VoiceInvokePlanner.plan(
                phrase,
                seatAction(),
                catalog,
                slotOverride = VoiceSlotParser.Slot.Option("heat_1"),
            )
            assertTrue("«$phrase» wheel $wheel", wheel is VoiceInvokePlanner.Plan.Fail)
            assertTrue("«$phrase» seat $seat", seat is VoiceInvokePlanner.Plan.Fail)
        }
        assertFalse(CommandMatch.isUserCancel("оставь подогрев сиденья, включи руль"))
        assertImmediate("оставь подогрев сиденья, включи руль", STEER, "on")
        assertImmediate("включи подогрев сиденья, оставь", SEAT, 2)
    }

    @Test
    fun doubleNegation_doesNotTurnTheWheelOn() {
        val wheel = catalog.actionTypes.first { it.propertyId == STEER }
        for (phrase in listOf(
            "не подогревай сиденье, не включай руль",
            "не включай подогрев сиденья, не включай руль",
            "не грей сиденье не включай руль",
        )) {
            assertNotProperty(phrase, STEER)
            assertNotProperty(phrase, SEAT)
            val on = VoiceInvokePlanner.plan(
                phrase,
                wheel,
                catalog,
                slotOverride = VoiceSlotParser.Slot.Binary(true),
            )
            val seat = VoiceInvokePlanner.plan(
                phrase,
                seatAction(),
                catalog,
                slotOverride = VoiceSlotParser.Slot.Option("heat_1"),
            )
            assertTrue("«$phrase» wheel $on", on is VoiceInvokePlanner.Plan.Fail)
            assertTrue("«$phrase» seat $seat", seat is VoiceInvokePlanner.Plan.Fail)
        }
        assertImmediate("не подогревай сиденье, включи руль", STEER, "on")
        assertNotProperty("не подогревай сиденье, включи руль", SEAT)
    }

    @Test
    fun excludedSeat_isNotReclaimedByBareHeat() {
        for (phrase in listOf(
            "оставь подогрев сиденья, включи подогрев",
            "оставь подогрев сиденья и включи подогрев",
        )) {
            val intent = resolve(phrase)
            assertTrue("«$phrase» → $intent", intent is VoiceIntent.Clarify)
            assertNotProperty(phrase, SEAT)
            assertNotProperty(phrase, PASSENGER_SEAT)
            assertNotProperty(phrase, STEER)
            val seat = VoiceInvokePlanner.plan(
                phrase,
                seatAction(),
                catalog,
                slotOverride = VoiceSlotParser.Slot.Option("heat_1"),
            )
            val wheel = VoiceInvokePlanner.plan(
                phrase,
                catalog.actionTypes.first { it.propertyId == STEER },
                catalog,
                slotOverride = VoiceSlotParser.Slot.Binary(true),
            )
            assertTrue("«$phrase» seat $seat", seat is VoiceInvokePlanner.Plan.Fail)
            assertTrue("«$phrase» wheel $wheel", wheel is VoiceInvokePlanner.Plan.Fail)
        }
    }

    @Test
    fun sameSeatAfterLeave_writesThatSeat() {
        for (phrase in listOf(
            "оставь подогрев сиденья, включи подогрев сиденья",
            "оставь подогрев сиденья и включи подогрев сиденья",
        )) {
            assertImmediate(phrase, SEAT, 2)
            assertNotProperty(phrase, STEER)
            assertNotProperty(phrase, PASSENGER_SEAT)
            val wheel = VoiceInvokePlanner.plan(
                phrase,
                catalog.actionTypes.first { it.propertyId == STEER },
                catalog,
                slotOverride = VoiceSlotParser.Slot.Binary(true),
            )
            assertTrue("«$phrase» wheel $wheel", wheel is VoiceInvokePlanner.Plan.Fail)
        }
        assertImmediate("оставь подогрев сиденья, включи руль", STEER, "on")
        assertNotProperty("оставь подогрев сиденья, включи руль", SEAT)
    }

    @Test
    fun pastReportWithoutReasonWord_doesNotWrite() {
        val reports = listOf(
            "ночная тема выключилась" to "app_theme",
            "дневная тема выключилась" to "app_theme",
            "ночная тема сменилась" to "app_theme",
            "дневная тема сменилась" to "app_theme",
            "ночная тема поменялась" to "app_theme",
            "с чего тема сменилась" to "app_theme",
            "с чего тема переключилась" to "app_theme",
            "из-за чего тема переключилась" to "app_theme",
            "чего это тема переключилась" to "app_theme",
            "опять тема переключилась" to "app_theme",
            "как так тема переключилась" to "app_theme",
            "че тема переключилась" to "app_theme",
            "фары выключились" to "headlight_mode",
            "фары выключилось" to "headlight_mode",
            "фары отключились" to "headlight_mode",
            "кондиционер выключился" to "hvac_power",
            "кондиционер выключилась" to "hvac_power",
            "кондиционер отключился" to "hvac_power",
            "стабилизация отключилась" to "esp_off",
            "стабилизация выключилась" to "esp_off",
            "опять фары выключились" to "headlight_mode",
            "с чего фары выключились" to "headlight_mode",
        )
        for ((phrase, signalId) in reports) {
            assertTrue("«$phrase»", CommandMatch.isStatusInquiry(phrase))
            assertTrue(CommandMatch.binaryOn(phrase) == null)
            assertQuery(phrase, signalId)
            val hu = catalog.actionTypes.first { it.actionType == "set_hu_day_night_theme" }
            val app = catalog.actionTypes.first { it.actionType == "toggle_app_day_night_theme" }
            val themed = VoiceInvokePlanner.plan(phrase, hu, catalog)
            val toggled = VoiceInvokePlanner.plan(phrase, app, catalog)
            assertTrue("«$phrase» hu $themed", themed is VoiceInvokePlanner.Plan.Fail)
            assertTrue("«$phrase» app $toggled", toggled is VoiceInvokePlanner.Plan.Fail)
        }
        val lights = catalog.actionTypes.first { it.propertyId == LIGHT }
        val esp = catalog.actionTypes.first { it.propertyId == ESP }
        val ac = catalog.actionTypes.first { it.propertyId == HVAC_POWER }
        for (phrase in listOf("фары выключились", "стабилизация отключилась", "кондиционер выключилась")) {
            val tool = when {
                phrase.startsWith("фары") -> lights
                phrase.startsWith("стаб") -> esp
                else -> ac
            }
            val plan = VoiceInvokePlanner.plan(
                phrase,
                tool,
                catalog,
                slotOverride = VoiceSlotParser.Slot.Binary(true),
            )
            assertTrue("«$phrase» $plan", plan is VoiceInvokePlanner.Plan.Fail)
        }
        assertFalse(CommandMatch.isStatusInquiry("опять включи фары"))
        assertFalse(CommandMatch.isStatusInquiry("когда холодно включи подогрев руля"))
        assertImmediate("когда холодно включи подогрев руля", STEER, "on")
    }

    @Test
    fun bareImperativeAfterReason_usesLaterPolarity() {
        val wheel = catalog.actionTypes.first { it.propertyId == STEER }
        val off = listOf(
            "зачем включать подогрев руля, выключи",
            "когда включать подогрев руля, выключи",
            "зачем включать подогрев руля выключи",
        )
        for (phrase in off) {
            assertEquals("«$phrase»", false, CommandMatch.directedBinary(wheel, phrase))
            assertEquals(false, CommandMatch.binaryOn(phrase))
            assertImmediate(phrase, STEER, "off")
            assertNotProperty(phrase, SEAT)
            val modelOn = VoiceInvokePlanner.plan(
                phrase,
                wheel,
                catalog,
                slotOverride = VoiceSlotParser.Slot.Binary(true),
            )
            assertEquals(
                "off",
                (modelOn as VoiceInvokePlanner.Plan.Immediate).payload.getString("value"),
            )
        }
        val on = listOf(
            "зачем выключать подогрев руля, включи",
            "когда выключать подогрев руля, включи",
        )
        for (phrase in on) {
            assertEquals("«$phrase»", true, CommandMatch.directedBinary(wheel, phrase))
            assertImmediate(phrase, STEER, "on")
            assertNotProperty(phrase, SEAT)
        }
        assertImmediate("зачем включать кондиционер, выключи", HVAC_POWER, "off")
        assertImmediate("зачем выключать кондиционер, включи", HVAC_POWER, "on")
        assertNotProperty("зачем включать кондиционер, выключи", STEER)
        assertImmediate("зачем включать подогрев руля, выключи его", STEER, "off")
        assertImmediate("зачем выключать подогрев руля, включи его", STEER, "on")
    }

    @Test
    fun nominativeSeatWithTrailingLeave_staysOffTheWheel() {
        val off = listOf(
            "выключи подогрев сиденье оставь",
            "выключи подогрев сиденье, оставь",
            "выключи подогрев сидение оставь",
            "выключи подогрев сидение, оставь",
            "выключи подогрев кресло оставь",
            "выключи подогрев кресло, оставь",
            "выключи подогрев на сиденье оставь",
            "выключи подогрев на сиденье, оставь",
            "выключи подогрев на сидение, оставь",
            "выключи подогрев в кресле, оставь",
            "выключи подогрев в кресле оставь",
        )
        for (phrase in off) {
            assertImmediate(phrase, SEAT, 1)
            assertNotProperty(phrase, STEER)
            assertNotProperty(phrase, PASSENGER_SEAT)
            val wheel = VoiceInvokePlanner.plan(
                phrase,
                catalog.actionTypes.first { it.propertyId == STEER },
                catalog,
                slotOverride = VoiceSlotParser.Slot.Binary(false),
            )
            assertTrue("«$phrase» wheel $wheel", wheel is VoiceInvokePlanner.Plan.Fail)
        }
        assertImmediate("включи подогрев в кресле, оставь", SEAT, 2)
        assertNotProperty("включи подогрев в кресле, оставь", STEER)
        assertImmediate("выключи подогрев, сиденье оставь", STEER, "off")
        assertNotProperty("выключи подогрев, сиденье оставь", SEAT)
    }

    @Test
    fun changedThemeReport_staysAQueryAndLiveVerbsStillWrite() {
        for (phrase in listOf(
            "ночная тема сменилась",
            "дневная тема сменилась",
            "ночная тема поменялась",
            "с чего тема сменилась",
        )) {
            assertTrue("«$phrase»", CommandMatch.isStatusInquiry(phrase))
            assertTrue(CommandMatch.isThemeStatusQuestion(phrase))
            assertQuery(phrase, "app_theme")
            val hu = catalog.actionTypes.first { it.actionType == "set_hu_day_night_theme" }
            val plan = VoiceInvokePlanner.plan(phrase, hu, catalog)
            assertTrue("«$phrase» $plan", plan is VoiceInvokePlanner.Plan.Fail)
        }
        val app = resolve("смени тему")
        assertEquals(
            "toggle_app_day_night_theme",
            (app as VoiceIntent.InvokeAction).action.actionType,
        )
        val swapped = resolve("поменяй тему")
        assertEquals(
            "toggle_app_day_night_theme",
            (swapped as VoiceIntent.InvokeAction).action.actionType,
        )
        val night = resolve("включи ночную тему")
        assertEquals(
            "set_hu_day_night_theme",
            (night as VoiceIntent.InvokeAction).action.actionType,
        )
        val on = "зачем выключать ночную тему, включи"
        assertFalse(CommandMatch.rejectsNamedThemeWrite(on))
        val enabled = resolve(on)
        assertTrue("«$on» → $enabled", enabled is VoiceIntent.InvokeAction)
        assertEquals(
            "set_hu_day_night_theme",
            (enabled as VoiceIntent.InvokeAction).action.actionType,
        )
        val dark = VoiceInvokePlanner.plan(on, enabled.action, catalog)
        assertEquals(
            "dark",
            (dark as VoiceInvokePlanner.Plan.Immediate).payload.getString("stringValue"),
        )
        val held = resolve("зачем выключать ночную тему")
        assertTrue("infinitive → $held", held is VoiceIntent.Clarify)
    }

    @Test
    fun daylightAndRunningLights_areNotAThemeDismiss() {
        for (phrase in listOf("выключи дневной свет", "выключи ночной свет")) {
            assertFalse("«$phrase»", CommandMatch.rejectsNamedThemeWrite(phrase))
            val intent = resolve(phrase)
            assertTrue("«$phrase» → $intent", intent !is VoiceIntent.Clarify)
            assertImmediate(phrase, LIGHT, 4)
        }
        val drl = "выключи дневные ходовые огни"
        assertFalse(CommandMatch.rejectsNamedThemeWrite(drl))
        val intent = resolve(drl)
        assertTrue("«$drl» → $intent", intent !is VoiceIntent.Clarify)
        assertQuery(drl, "drl")
        val bareDrl = "выключи дневные ходовые"
        val bare = resolve(bareDrl)
        assertTrue("«$bareDrl» → $bare", bare is VoiceIntent.QuerySignal)
        assertEquals("drl", (bare as VoiceIntent.QuerySignal).signal.id)
        assertQuery("зачем включать дневные ходовые", "drl")
        val drlThenOff = "зачем включать дневные ходовые, выключи"
        assertQuery(drlThenOff, "drl")
        val drlThenMusic = "зачем включать дневные ходовые, выключи музыку"
        val paused = resolve(drlThenMusic)
        assertTrue("«$drlThenMusic» → $paused", paused is VoiceIntent.InvokeAction)
        assertEquals(
            "media_play_pause",
            (paused as VoiceIntent.InvokeAction).action.actionType,
        )
        val drlThenPlay = "зачем включать дневные ходовые, включи музыку"
        val played = resolve(drlThenPlay)
        assertTrue("«$drlThenPlay» → $played", played is VoiceIntent.InvokeAction)
        assertEquals(
            "media_play",
            (played as VoiceIntent.InvokeAction).action.actionType,
        )
        for (phrase in listOf("выключи ночную", "убери дневную", "выключи дневную")) {
            assertTrue("«$phrase»", CommandMatch.rejectsNamedThemeWrite(phrase))
            assertTrue(resolve(phrase) is VoiceIntent.Clarify)
        }
    }

    @Test
    fun reasonThenHeadlightsOff_writesOffInsteadOfReading() {
        val phrase = "зачем включать фары, выключи"
        assertFalse(CommandMatch.isStatusInquiry(phrase))
        assertEquals(false, CommandMatch.binaryOn(phrase))
        assertImmediate(phrase, LIGHT, 4)
        val lights = catalog.actionTypes.first { it.propertyId == LIGHT }
        val modelOn = VoiceInvokePlanner.plan(
            phrase,
            lights,
            catalog,
            slotOverride = VoiceSlotParser.Slot.Option("AUTO"),
        )
        assertEquals(4, (modelOn as VoiceInvokePlanner.Plan.Immediate).payload.getInt("value"))
    }

    @Test
    fun laterEnableWithAnotherObject_doesNotWriteNightTheme() {
        val hu = catalog.actionTypes.first { it.actionType == "set_hu_day_night_theme" }
        val music = "зачем выключать ночную тему, включи музыку"
        val wheel = "зачем выключать ночную тему, включи подогрев руля"
        for (phrase in listOf(music, wheel)) {
            assertTrue("«$phrase»", CommandMatch.rejectsNamedThemeWrite(phrase))
            val planned = VoiceInvokePlanner.plan(phrase, hu, catalog)
            assertTrue("«$phrase» $planned", planned is VoiceInvokePlanner.Plan.Fail)
        }
        val played = resolve(music)
        assertTrue("«$music» → $played", played is VoiceIntent.InvokeAction)
        assertEquals(
            "media_play",
            (played as VoiceIntent.InvokeAction).action.actionType,
        )
        assertImmediate(wheel, STEER, "on")
        val sport = "зачем выключать ночную тему, включи спорт режим"
        val eco = "зачем выключать ночную тему, включи эко режим"
        val snow = "зачем выключать ночную тему, включи режим снег"
        val mud = "зачем выключать ночную тему, включи режим грязь"
        val sand = "зачем выключать ночную тему, включи режим песок"
        val climate = "зачем выключать ночную тему, включи климат"
        val hatch = "зачем выключать ночную тему, включи люк"
        for (phrase in listOf(sport, eco, snow, mud, sand, climate, hatch)) {
            assertTrue("«$phrase»", CommandMatch.rejectsNamedThemeWrite(phrase))
            val planned = VoiceInvokePlanner.plan(phrase, hu, catalog)
            assertTrue("«$phrase» $planned", planned is VoiceInvokePlanner.Plan.Fail)
        }
        assertImmediate(sport, DRIVE, 1)
        assertImmediate(eco, DRIVE, 2)
        assertImmediate(snow, DRIVE, 3)
        assertImmediate(mud, DRIVE, 4)
        assertImmediate(sand, DRIVE, 5)
        assertImmediate(climate, HVAC_POWER, "on")
        val opened = resolve(hatch)
        assertTrue("«$hatch» → $opened", opened is VoiceIntent.InvokeAction)
        assertEquals(SUNROOF, (opened as VoiceIntent.InvokeAction).action.propertyId)
        val hers = "зачем выключать ночную тему, включи её"
        assertFalse(CommandMatch.rejectsNamedThemeWrite(hers))
        val enabled = resolve(hers)
        assertEquals(
            "set_hu_day_night_theme",
            (enabled as VoiceIntent.InvokeAction).action.actionType,
        )
        val dark = VoiceInvokePlanner.plan(hers, (enabled as VoiceIntent.InvokeAction).action, catalog)
        assertEquals(
            "dark",
            (dark as VoiceInvokePlanner.Plan.Immediate).payload.getString("stringValue"),
        )
    }

    @Test
    fun laterEnableWithoutReason_usesThatClauseVerb() {
        val hu = catalog.actionTypes.first { it.actionType == "set_hu_day_night_theme" }
        val hatch = "выключи ночную тему, включи люк"
        val beam = "выключи ночную тему, включи ближний свет"
        val sport = "выключи ночную тему, включи спорт режим"
        val eco = "выключи ночную тему, включи эко режим"
        val sportOff = "отключи ночную тему, включи спорт режим"
        val sportAnd = "выключи ночную тему и включи спорт режим"
        val ecoAnd = "отключи ночную тему и включи эко режим"
        for (phrase in listOf(hatch, beam, sport, eco, sportOff, sportAnd, ecoAnd)) {
            assertTrue("«$phrase»", CommandMatch.rejectsNamedThemeWrite(phrase))
            val theme = VoiceInvokePlanner.plan(phrase, hu, catalog)
            assertTrue("«$phrase» theme $theme", theme is VoiceInvokePlanner.Plan.Fail)
        }
        assertImmediate(hatch, SUNROOF, 11)
        assertImmediate(beam, LIGHT, 3)
        assertImmediate(sport, DRIVE, 1)
        assertImmediate(eco, DRIVE, 2)
        assertImmediate(sportOff, DRIVE, 1)
        assertImmediate(sportAnd, DRIVE, 1)
        assertImmediate(ecoAnd, DRIVE, 2)
        val bare = "зачем выключать ночную тему, включи"
        val enabled = resolve(bare)
        assertEquals(
            "set_hu_day_night_theme",
            (enabled as VoiceIntent.InvokeAction).action.actionType,
        )
        val dark = VoiceInvokePlanner.plan(bare, enabled.action, catalog)
        assertEquals(
            "dark",
            (dark as VoiceInvokePlanner.Plan.Immediate).payload.getString("stringValue"),
        )
    }

    @Test
    fun themeQuestionThenNamedDriveMode_writesThatMode() {
        val hu = catalog.actionTypes.first { it.actionType == "set_hu_day_night_theme" }
        val sport = "зачем выключать ночную тему, спорт режим"
        val eco = "зачем выключать ночную тему, эко режим"
        for (phrase in listOf(sport, eco)) {
            assertTrue("«$phrase»", CommandMatch.rejectsNamedThemeWrite(phrase))
            val theme = VoiceInvokePlanner.plan(phrase, hu, catalog)
            assertTrue("«$phrase» theme $theme", theme is VoiceInvokePlanner.Plan.Fail)
            assertFalse(CommandMatch.isStatusInquiry(phrase))
        }
        assertImmediate(sport, DRIVE, 1)
        assertImmediate(eco, DRIVE, 2)
        for (phrase in listOf(
            "зачем выключать ночную тему, спорт и эко",
            "зачем выключать ночную тему, спорт режим руля",
        )) {
            val intent = resolve(phrase)
            assertTrue("«$phrase» → $intent", intent is VoiceIntent.Clarify)
            assertEquals(
                CommandMatch.DRIVE_CLARIFY,
                (intent as VoiceIntent.Clarify).message,
            )
        }
        val held = resolve("зачем выключать ночную тему")
        assertTrue(held is VoiceIntent.Clarify)
        assertEquals(CommandMatch.NEGATION_HOLD, (held as VoiceIntent.Clarify).message)
    }

    @Test
    fun themeQuestionWithoutDismiss_writesDriveModeNotDark() {
        val driveWrite = catalog.actionTypes.first { it.propertyId == DRIVE }.write
            ?: error("drive mode write schema")
        val richer = catalog.copy(
            signals = listOf(
                signal(
                    "drive_mode",
                    "Режим движения",
                    listOf("режим езды", "драйв мод", "какой режим"),
                ),
            ) + catalog.signals,
            actionTypes = listOf(
                command(
                    propertyId = 149,
                    label = "Режим движения 6DCT",
                    aliases = listOf("режим движения 6dct"),
                    signalId = "drive_mode_6dct",
                    write = driveWrite,
                ),
            ) + catalog.actionTypes,
        )
        val hu = richer.actionTypes.first { it.actionType == "set_hu_day_night_theme" }
        val sport = listOf(
            "зачем ночная тема, спорт режим",
            "почему ночная тема, спорт режим",
            "когда ночная тема, спорт режим",
            "зачем дневная тема, спорт режим",
        )
        val eco = listOf(
            "почему ночная тема, эко режим",
            "отчего ночная тема, эко режим",
        )
        for (phrase in sport + eco + listOf("когда ночная тема, режим снег")) {
            assertEquals(
                "«$phrase»",
                CommandMatch.DriveTail.Unique,
                CommandMatch.themeQuestionDriveTail(phrase),
            )
            assertTrue("«$phrase»", CommandMatch.rejectsNamedThemeWrite(phrase))
            assertFalse("«$phrase»", CommandMatch.isStatusInquiry(phrase))
            val theme = VoiceInvokePlanner.plan(phrase, hu, richer)
            assertTrue("«$phrase» theme $theme", theme is VoiceInvokePlanner.Plan.Fail)
        }
        for (phrase in sport) {
            assertDriveMode(phrase, richer, 1)
            assertImmediate(phrase, DRIVE, 1)
        }
        for (phrase in eco) {
            assertDriveMode(phrase, richer, 2)
            assertImmediate(phrase, DRIVE, 2)
        }
        assertDriveMode("когда ночная тема, режим снег", richer, 3)
        val mixed = "зачем ночная тема, спорт и эко"
        assertEquals(CommandMatch.DriveTail.Ambiguous, CommandMatch.themeQuestionDriveTail(mixed))
        assertHoldsThemeAndDrive(mixed, CommandMatch.DRIVE_CLARIFY)
        val asked = "зачем ночная тема"
        val bareQuestion = resolve(asked)
        if (bareQuestion is VoiceIntent.InvokeAction) {
            assertNotEquals("set_hu_day_night_theme", bareQuestion.action.actionType)
            assertNotEquals(DRIVE, bareQuestion.action.propertyId)
        }
        val askedTheme = VoiceInvokePlanner.plan(asked, hu, richer)
        assertTrue("«$asked» $askedTheme", askedTheme is VoiceInvokePlanner.Plan.Fail)
        assertHoldsThemeAndDrive("зачем выключать ночную тему", CommandMatch.NEGATION_HOLD)
        assertDriveMode("зачем выключать ночную тему, спорт режим", richer, 1)
    }

    @Test
    fun themeQuestionEnableNamesDriveMode_writesModeNotDark() {
        val driveWrite = catalog.actionTypes.first { it.propertyId == DRIVE }.write
            ?: error("drive mode write schema")
        val richer = catalog.copy(
            signals = listOf(
                signal(
                    "drive_mode",
                    "Режим движения",
                    listOf("режим езды", "драйв мод", "какой режим"),
                ),
            ) + catalog.signals,
            actionTypes = listOf(
                command(
                    propertyId = 149,
                    label = "Режим движения 6DCT",
                    aliases = listOf("режим движения 6dct"),
                    signalId = "drive_mode_6dct",
                    write = driveWrite,
                ),
            ) + catalog.actionTypes,
        )
        val hu = richer.actionTypes.first { it.actionType == "set_hu_day_night_theme" }
        val sport = listOf(
            "зачем ночная тема, включи спорт",
            "почему ночная тема, включи спорт",
            "когда ночная тема, включи спорт",
            "зачем ночная тема, включите спорт режим",
            "зачем ночная тема, поставь спорт режим",
            "зачем ночная тема, спорт режим включи",
            "зачем ночная тема и включи спорт режим",
        )
        val eco = listOf(
            "зачем ночная тема, включи эко",
            "почему ночная тема, включи эко",
            "когда ночная тема, включи эко",
            "зачем ночная тема, сделай эко режим",
        )
        val snow = listOf(
            "зачем ночная тема, включи снег",
            "почему ночная тема, включи снег",
            "когда ночная тема, включи снег",
        )
        val mud = listOf("зачем ночная тема, включи грязь")
        val sand = listOf("почему ночная тема, включи песок")
        for ((phrases, value) in listOf(sport to 1, eco to 2, snow to 3, mud to 4, sand to 5)) {
            for (phrase in phrases) {
                assertEquals(
                    "«$phrase»",
                    CommandMatch.DriveTail.Unique,
                    CommandMatch.themeQuestionDriveTail(phrase),
                )
                assertTrue("«$phrase»", CommandMatch.rejectsNamedThemeWrite(phrase))
                assertFalse("«$phrase»", CommandMatch.isStatusInquiry(phrase))
                val theme = VoiceInvokePlanner.plan(phrase, hu, richer)
                assertTrue("«$phrase» theme $theme", theme is VoiceInvokePlanner.Plan.Fail)
                val intent = resolve(phrase, richer)
                assertTrue("«$phrase» → $intent", intent is VoiceIntent.InvokeAction)
                intent as VoiceIntent.InvokeAction
                assertEquals("drive_mode", intent.action.signalId)
                assertNotEquals(
                    "set_hu_day_night_theme",
                    intent.action.actionType,
                )
                assertDriveMode(phrase, richer, value)
            }
        }
        for (phrase in listOf(
            "зачем ночная тема, включи",
            "зачем ночная тема, включи её",
            "зачем выключать ночную тему, включи",
            "зачем выключать ночную тему, включи её",
        )) {
            assertEquals(
                "«$phrase»",
                CommandMatch.DriveTail.None,
                CommandMatch.themeQuestionDriveTail(phrase),
            )
            val enabled = resolve(phrase, richer)
            assertEquals(
                "set_hu_day_night_theme",
                (enabled as VoiceIntent.InvokeAction).action.actionType,
            )
            val dark = VoiceInvokePlanner.plan(phrase, enabled.action, richer)
            assertEquals(
                "dark",
                (dark as VoiceInvokePlanner.Plan.Immediate).payload.getString("stringValue"),
            )
        }
        assertHoldsThemeAndDrive("зачем ночная тема и спорт режим", CommandMatch.NEGATION_HOLD)
        assertHoldsThemeAndDrive("зачем ночная тема, не спорт режим", CommandMatch.NEGATION_HOLD)
        assertHoldsThemeAndDrive("зачем выключать ночную тему", CommandMatch.NEGATION_HOLD)
        assertImmediate("выключи ночную тему, включи спорт", DRIVE, 1)
        assertImmediate("выключи ночную тему, включи люк", SUNROOF, 11)
        assertImmediate("выключи ночную тему, включи ближний свет", LIGHT, 3)
    }

    @Test
    fun themeQuestionThenNamedDevice_writesThatDeviceNotDark() {
        // Collisions from the real External API catalog: «режим климата»,
        // «передний климат», beam height, and «громкость музыки».
        val source = catalog.copy(
            actionTypes = catalog.actionTypes + listOf(
                command(
                    propertyId = 201,
                    label = "Режим климата",
                    aliases = listOf("режим климата"),
                    signalId = "hvac_custom",
                    write = binary,
                ),
                command(
                    propertyId = 111,
                    label = "Передний климат",
                    aliases = listOf("передний климат"),
                    signalId = "hvac_front_off",
                    write = binary,
                ),
                CatalogAction(
                    type = "builtin",
                    actionType = "set_media_volume",
                    label = "Громкость медиа",
                    safety = "safe",
                    voiceAliasesRu = listOf("громкость музыки", "громкость"),
                    write = CatalogWriteSchema(
                        kind = CatalogWriteSchema.KIND_NUMBER,
                        min = 0.0,
                        max = 31.0,
                        step = 1.0,
                    ),
                ),
            ),
        )
        val hu = source.actionTypes.first { it.actionType == "set_hu_day_night_theme" }
        val sunroof = listOf(
            "зачем ночная тема, включи люк",
            "почему ночная тема, включи люк",
            "когда ночная тема, включи люк",
            "зачем ночная тема, открой люк",
            "почему ночная тема, открой люк",
            "когда ночная тема, открой люк",
            "зачем ночная тема, люк включи",
            "зачем ночная тема и включи люк",
            "зачем ночная тема, включите люк",
            "зачем ночная тема, поставь люк",
            "почему ночная тема, поставь люк",
            "когда ночная тема, поставь люк",
            "зачем ночная тема, сделай люк",
            "почему ночная тема, сделай люк",
            "когда ночная тема, сделай люк",
        )
        for (phrase in sunroof) {
            assertTrue("«$phrase»", CommandMatch.skipsHuThemeForDeviceCommand(phrase))
            assertImmediate(phrase, SUNROOF, 11, source)
            assertThemePlanFails(phrase, hu, source)
        }
        for (phrase in listOf(
            "зачем ночная тема, включи музыку",
            "почему ночная тема, включи музыку",
            "когда ночная тема, включи музыку",
            "зачем ночная тема, поставь музыку",
            "почему ночная тема, поставь музыку",
        )) {
            assertMediaPlay(phrase, source)
            assertThemePlanFails(phrase, hu, source)
        }
        for (phrase in listOf(
            "зачем ночная тема, включи климат",
            "почему ночная тема, включи климат",
            "когда ночная тема, включи климат",
            "зачем ночная тема, включи кондиционер",
            "почему ночная тема, включи кондиционер",
            "зачем ночная тема, сделай климат",
            "когда ночная тема, сделай климат",
            "зачем ночная тема, поставь климат",
            "почему ночная тема, поставь климат",
        )) {
            assertImmediate(phrase, HVAC_POWER, "on", source)
            assertThemePlanFails(phrase, hu, source)
        }
        for (phrase in listOf(
            "зачем ночная тема, включи ближний свет",
            "почему ночная тема, включи ближний свет",
            "когда ночная тема, включи ближний свет",
        )) {
            assertImmediate(phrase, LIGHT, 3, source)
            assertThemePlanFails(phrase, hu, source)
        }
        for (phrase in listOf(
            "зачем ночная тема, включи подогрев руля",
            "почему ночная тема, включи подогрев руля",
            "когда ночная тема, включи подогрев руля",
        )) {
            assertImmediate(phrase, STEER, "on", source)
            assertThemePlanFails(phrase, hu, source)
        }
        for (phrase in listOf(
            "зачем ночная тема, включи",
            "зачем ночная тема, включи её",
            "зачем выключать ночную тему, включи",
        )) {
            assertFalse("«$phrase»", CommandMatch.skipsHuThemeForDeviceCommand(phrase))
            val enabled = resolve(phrase, source)
            assertEquals(
                "set_hu_day_night_theme",
                (enabled as VoiceIntent.InvokeAction).action.actionType,
            )
            val dark = VoiceInvokePlanner.plan(phrase, enabled.action, source)
            assertEquals(
                "dark",
                (dark as VoiceInvokePlanner.Plan.Immediate).payload.getString("stringValue"),
            )
        }
        assertImmediate("зачем ночная тема, включи спорт", DRIVE, 1, source)
        assertImmediate("почему ночная тема, включи эко", DRIVE, 2, source)
        assertImmediate("выключи ночную тему, включи люк", SUNROOF, 11, source)
        assertHoldsThemeAndDrive("зачем ночная тема, не спорт", CommandMatch.NEGATION_HOLD)
        assertHoldsThemeAndDrive("зачем ночная тема, не спорт режим", CommandMatch.NEGATION_HOLD)
    }

    @Test
    fun bareNotSport_doesNotWriteSport() {
        for (phrase in listOf("не спорт", "не спорт режим", "не в спорт")) {
            assertTrue("«$phrase»", CommandMatch.refusesNegatedDriveMode(phrase))
            val intent = resolve(phrase)
            assertTrue("«$phrase» → $intent", intent is VoiceIntent.Clarify)
            assertEquals(CommandMatch.NEGATION_HOLD, (intent as VoiceIntent.Clarify).message)
            val drive = catalog.actionTypes.first { it.propertyId == DRIVE }
            val plan = VoiceInvokePlanner.plan(phrase, drive, catalog)
            assertTrue("«$phrase» $plan", plan is VoiceInvokePlanner.Plan.Fail)
        }
        assertFalse(CommandMatch.refusesNegatedDriveMode("включи спорт"))
        assertImmediate("включи спорт", DRIVE, 1)
        assertImmediate("включи спорт режим", DRIVE, 1)
    }

    @Test
    fun negatedDriveTail_doesNotWriteSport() {
        for (phrase in listOf(
            "зачем выключать ночную тему, не спорт режим",
            "почему выключать ночную тему, не спорт режим",
            "когда выключать ночную тему, не эко режим",
            "зачем выключать ночную тему, не в спорт режим",
            "зачем ночная тема, не спорт режим",
        )) {
            assertEquals(
                "«$phrase»",
                CommandMatch.DriveTail.Refused,
                CommandMatch.themeQuestionDriveTail(phrase),
            )
            assertTrue("«$phrase»", CommandMatch.isStatusInquiry(phrase))
            assertHoldsThemeAndDrive(phrase, CommandMatch.NEGATION_HOLD)
        }
    }

    @Test
    fun themeAndModeConjunction_doesNotWriteSport() {
        for (phrase in listOf(
            "зачем выключать ночную тему и спорт режим",
            "почему ночная тема и спорт режим",
            "когда ночная тема и эко режим",
            "зачем выключать ночную тему, и спорт режим",
        )) {
            assertEquals(
                "«$phrase»",
                CommandMatch.DriveTail.Refused,
                CommandMatch.themeQuestionDriveTail(phrase),
            )
            assertHoldsThemeAndDrive(phrase, CommandMatch.NEGATION_HOLD)
        }
        val enabled = "зачем выключать ночную тему и включи спорт режим"
        assertEquals(CommandMatch.DriveTail.None, CommandMatch.themeQuestionDriveTail(enabled))
        assertTrue(CommandMatch.rejectsNamedThemeWrite(enabled))
        val hu = catalog.actionTypes.first { it.actionType == "set_hu_day_night_theme" }
        val theme = VoiceInvokePlanner.plan(enabled, hu, catalog)
        assertTrue("«$enabled» theme $theme", theme is VoiceInvokePlanner.Plan.Fail)
        assertImmediate(enabled, DRIVE, 1)
        assertEquals(
            CommandMatch.DriveTail.Ambiguous,
            CommandMatch.themeQuestionDriveTail("зачем выключать ночную тему, спорт и эко"),
        )
    }

    @Test
    fun reasonHeadlightsThenMusicOff_doesNotWriteLights() {
        val phrase = "зачем включать фары, выключи музыку"
        val intent = resolve(phrase)
        assertTrue("«$phrase» → $intent", intent is VoiceIntent.InvokeAction)
        assertEquals(
            "media_play_pause",
            (intent as VoiceIntent.InvokeAction).action.actionType,
        )
        assertNotProperty(phrase, LIGHT)
        val lights = catalog.actionTypes.first { it.propertyId == LIGHT }
        val plan = VoiceInvokePlanner.plan(phrase, lights, catalog)
        assertTrue("«$phrase» $plan", plan is VoiceInvokePlanner.Plan.Fail)
        val forced = VoiceInvokePlanner.plan(
            phrase,
            lights,
            catalog,
            slotOverride = VoiceSlotParser.Slot.Binary(false),
        )
        assertTrue("«$phrase» forced $forced", forced is VoiceInvokePlanner.Plan.Fail)
    }

    @Test
    fun differentSeatLeave_asksWhichSeat() {
        for (phrase in listOf(
            "оставь подогрев сиденья пассажира, включи подогрев сиденья",
            "оставь подогрев сиденья, включи подогрев сиденья пассажира",
        )) {
            assertTrue("«$phrase»", CommandMatch.differentSeatLeave(phrase))
            val intent = resolve(phrase)
            assertTrue("«$phrase» → $intent", intent is VoiceIntent.Clarify)
            assertEquals(SeatGate.CLARIFY, (intent as VoiceIntent.Clarify).message)
            assertNotProperty(phrase, SEAT)
            assertNotProperty(phrase, PASSENGER_SEAT)
            assertNotProperty(phrase, STEER)
            for (propertyId in listOf(SEAT, PASSENGER_SEAT)) {
                val plan = VoiceInvokePlanner.plan(
                    phrase,
                    catalog.actionTypes.first { it.propertyId == propertyId },
                    catalog,
                    slotOverride = VoiceSlotParser.Slot.Option("heat_1"),
                )
                assertTrue("«$phrase» $propertyId $plan", plan is VoiceInvokePlanner.Plan.Fail)
            }
        }
        assertFalse(
            CommandMatch.differentSeatLeave("оставь подогрев сиденья, включи подогрев сиденья"),
        )
        assertFalse(
            CommandMatch.differentSeatLeave("оставь подогрев сиденья, включи руль"),
        )
    }

    @Test
    fun bareNightWord_doesNotWriteATheme() {
        val hu = catalog.actionTypes.first { it.actionType == "set_hu_day_night_theme" }
        val app = catalog.actionTypes.first { it.actionType == "toggle_app_day_night_theme" }
        for (phrase in listOf("выключи ночную", "убери ночную", "убери дневную", "выключи дневную")) {
            assertTrue("«$phrase»", CommandMatch.rejectsNamedThemeWrite(phrase))
            val intent = resolve(phrase)
            assertTrue("«$phrase» → $intent", intent is VoiceIntent.Clarify)
            val dark = VoiceInvokePlanner.plan(phrase, hu, catalog)
            val toggled = VoiceInvokePlanner.plan(phrase, app, catalog)
            assertTrue("«$phrase» hu $dark", dark is VoiceInvokePlanner.Plan.Fail)
            assertTrue("«$phrase» app $toggled", toggled is VoiceInvokePlanner.Plan.Fail)
        }
    }

    @Test
    fun nightModeOff_doesNotWriteATheme() {
        val phrase = "отключи ночной режим"
        assertTrue(CommandMatch.rejectsNamedThemeWrite(phrase))
        val intent = resolve(phrase)
        assertTrue("«$phrase» → $intent", intent is VoiceIntent.Clarify)
        val hu = catalog.actionTypes.first { it.actionType == "set_hu_day_night_theme" }
        val plan = VoiceInvokePlanner.plan(phrase, hu, catalog)
        assertTrue(plan is VoiceInvokePlanner.Plan.Fail)
        val app = catalog.actionTypes.first { it.actionType == "toggle_app_day_night_theme" }
        val toggled = VoiceInvokePlanner.plan("выключи ночную тему", app, catalog)
        assertTrue(toggled is VoiceInvokePlanner.Plan.Fail)
        val swapped = VoiceInvokePlanner.plan("смени тему", hu, catalog)
        assertTrue(swapped is VoiceInvokePlanner.Plan.Fail)
    }

    private fun assertSeatLeftAlone(phrase: String) {
        for (slot in listOf(
            VoiceSlotParser.Slot.Binary(false),
            VoiceSlotParser.Slot.Option("off"),
        )) {
            val plan = VoiceInvokePlanner.plan(phrase, seatAction(), catalog, slotOverride = slot)
            assertTrue("«$phrase» $slot → $plan", plan is VoiceInvokePlanner.Plan.Fail)
            if (plan is VoiceInvokePlanner.Plan.Immediate) {
                assertNotEquals(2, plan.payload.opt("value"))
            }
        }
    }

    @Test
    fun autoTheme_requiresTheThemeWord_andHeatDoesNotSwapToVent() {
        for (phrase in listOf(
            "включи авто",
            "включи режим авто",
            "режим авто",
            "выключи авто",
        )) {
            val intent = resolve(phrase)
            if (intent is VoiceIntent.InvokeAction) {
                assertNotEquals(
                    "«$phrase» via «${intent.matchedAlias}»",
                    "enable_head_unit_auto_theme",
                    intent.action.actionType,
                )
            }
        }
        assertImmediate("включи автоматический режим", HVAC_AUTO, "on")
        val theme = resolve("включи автотему")
        assertTrue("«включи автотему» → $theme", theme is VoiceIntent.InvokeAction)
        assertEquals(
            "enable_head_unit_auto_theme",
            (theme as VoiceIntent.InvokeAction).action.actionType,
        )
        assertImmediate("включи кондиционер почему жарко", HVAC_POWER, "on")
        val swapped = VoiceInvokePlanner.plan(
            "включи подогрев сиденья",
            seatAction(),
            catalog,
            slotOverride = VoiceSlotParser.Slot.Option("vent_1"),
        )
        assertTrue(swapped is VoiceInvokePlanner.Plan.Immediate)
        assertEquals(2, (swapped as VoiceInvokePlanner.Plan.Immediate).payload.getInt("value"))
        val ventKept = VoiceInvokePlanner.plan(
            "включи вентиляцию сиденья",
            seatAction(),
            catalog,
            slotOverride = VoiceSlotParser.Slot.Option("heat_1"),
        )
        assertEquals(5, (ventKept as VoiceInvokePlanner.Plan.Immediate).payload.getInt("value"))
        val musicSeat = VoiceInvokePlanner.plan(
            "включи музыку",
            seatAction(),
            catalog,
            slotOverride = VoiceSlotParser.Slot.Option("heat_1"),
        )
        assertTrue(musicSeat is VoiceInvokePlanner.Plan.Fail)
    }

    @Test
    fun crackOpen_usesVentOrTilt() {
        assertWindowValue("приоткрой окно водителя", FRONT_LEFT, "vent")
        assertWindowValue("открой окно водителя", FRONT_LEFT, "open")
        assertWindowValue("поставь окно водителя", FRONT_LEFT, "open")
        assertWindowValue("сделай стекло водителя", FRONT_LEFT, "open")
        assertWindowValue("приоткрой люк", SUNROOF, "vent")
        assertImmediate("приоткрой люк", SUNROOF, 12)
        assertImmediate("открой люк", SUNROOF, 11)
    }

    @Test
    fun contrastNegation_doesNotAuthorizeEsp() {
        val phrase = "выключи не стабилизацию а музыку"
        assertNotProperty(phrase, ESP)
        val intent = resolve(phrase)
        assertTrue("«$phrase» → $intent", intent is VoiceIntent.InvokeAction)
        assertEquals("media_play_pause", (intent as VoiceIntent.InvokeAction).action.actionType)
        val esp = catalog.actionTypes.first { it.propertyId == ESP }
        val plan = VoiceInvokePlanner.plan(
            phrase,
            esp,
            catalog,
            slotOverride = VoiceSlotParser.Slot.Binary(true),
        )
        assertTrue(plan is VoiceInvokePlanner.Plan.Fail)
        val objectThenVerb = VoiceInvokePlanner.plan(
            "стабилизацию выключи",
            esp,
            catalog,
            slotOverride = VoiceSlotParser.Slot.Binary(false),
        )
        assertTrue(objectThenVerb is VoiceInvokePlanner.Plan.Immediate)
        assertEquals(
            "on",
            (objectThenVerb as VoiceInvokePlanner.Plan.Immediate).payload.getString("value"),
        )
        val clarifyOff = VoiceInvokePlanner.plan(
            "выключить",
            esp,
            catalog,
            slotOverride = VoiceSlotParser.Slot.Binary(false),
        )
        assertTrue(clarifyOff is VoiceInvokePlanner.Plan.Immediate)
        assertEquals("on", (clarifyOff as VoiceInvokePlanner.Plan.Immediate).payload.getString("value"))
    }

    @Test
    fun pluralSeatVentAndEsp_followTheNamedTarget() {
        assertImmediate("подогрев сидений на три", SEAT, 4)
        assertImmediate("вентиляция сиденья на два", SEAT, 6)
        assertImmediate("вентиляцию сиденья на 2", SEAT, 6)
        assertImmediate("отключи esp", ESP, "on")
        assertImmediate("обдув на максимум", FAN, 8)
    }

    @Test
    fun seatVent_doesNotBecomeHeatOrFan() {
        val intent = resolve("включи вентиляцию сиденья")
        if (intent !is VoiceIntent.InvokeAction) return
        assertNotEquals(FAN, intent.action.propertyId)
        if (intent.action.propertyId == SEAT) {
            val plan = VoiceInvokePlanner.plan("включи вентиляцию сиденья", intent.action, catalog)
            assertTrue(plan is VoiceInvokePlanner.Plan.Immediate)
            assertEquals(5, (plan as VoiceInvokePlanner.Plan.Immediate).payload.getInt("value"))
        }
    }

    private fun assertDoesNotEnableOffSwitch(phrase: String, action: CatalogAction) {
        val plan = VoiceInvokePlanner.plan(
            phrase,
            action,
            catalog,
            slotOverride = VoiceSlotParser.Slot.Binary(true),
        )
        assertTrue("«$phrase» plan $plan", plan is VoiceInvokePlanner.Plan.Fail)
    }

    private fun assertDoesNotWriteOn(plan: VoiceInvokePlanner.Plan) {
        if (plan is VoiceInvokePlanner.Plan.Immediate) {
            assertNotEquals("on", plan.payload.opt("value"))
            assertNotEquals(true, plan.payload.opt("value"))
        } else {
            assertTrue(plan is VoiceInvokePlanner.Plan.Fail)
        }
    }

    private fun assertWindowClarify(phrase: String) {
        val intent = resolve(phrase, windows)
        assertTrue("«$phrase» → $intent", intent is VoiceIntent.Clarify)
        assertEquals(AliasNluMatcher.WINDOW_CLARIFY, (intent as VoiceIntent.Clarify).message)
    }

    private fun assertClarifySeat(phrase: String) {
        val intent = resolve(phrase)
        assertTrue("«$phrase» → $intent", intent is VoiceIntent.Clarify)
        if (intent is VoiceIntent.InvokeAction) {
            assertNotEquals(SEAT, intent.action.propertyId)
        }
    }

    private fun assertQuery(phrase: String, signalId: String) {
        val intent = resolve(phrase)
        assertTrue("«$phrase» → $intent", intent is VoiceIntent.QuerySignal)
        assertEquals(signalId, (intent as VoiceIntent.QuerySignal).signal.id)
    }

    private fun assertNoHeatWrite(phrase: String) {
        val intent = resolve(phrase)
        if (intent is VoiceIntent.InvokeAction) {
            assertNotEquals(SEAT, intent.action.propertyId)
            assertNotEquals(PASSENGER_SEAT, intent.action.propertyId)
            val plan = VoiceInvokePlanner.plan(phrase, intent.action, catalog)
            if (plan is VoiceInvokePlanner.Plan.Immediate) {
                assertNotEquals(2, plan.payload.opt("value"))
            }
        }
    }

    private fun assertWindowValue(phrase: String, propertyId: Int, value: String) {
        val intent = resolve(phrase, windows)
        assertTrue("«$phrase» → $intent", intent is VoiceIntent.InvokeAction)
        intent as VoiceIntent.InvokeAction
        assertEquals(propertyId, intent.action.propertyId)
        val plan = VoiceInvokePlanner.plan(phrase, intent.action, windows)
        assertTrue("«$phrase» plan $plan", plan is VoiceInvokePlanner.Plan.Immediate)
        assertEquals(value, (plan as VoiceInvokePlanner.Plan.Immediate).payload.getString("value"))
    }

    private fun seatAction(): CatalogAction = catalog.actionTypes.first { it.propertyId == SEAT }

    private fun assertWindow(phrase: String, propertyId: Int) {
        val intent = resolve(phrase, windows)
        assertTrue("«$phrase» → $intent", intent is VoiceIntent.InvokeAction)
        intent as VoiceIntent.InvokeAction
        assertEquals(propertyId, intent.action.propertyId)
    }

    private fun assertNotProperty(phrase: String, propertyId: Int) {
        val intent = resolve(phrase)
        if (intent is VoiceIntent.InvokeAction) {
            assertNotEquals(
                "«$phrase» invoked ${intent.action.label} via «${intent.matchedAlias}»",
                propertyId,
                intent.action.propertyId,
            )
        }
    }

    private fun assertNotOpenActuator(phrase: String) {
        val intent = resolve(phrase)
        if (intent !is VoiceIntent.InvokeAction) return
        assertNotEquals(
            "«$phrase» sunroof via «${intent.matchedAlias}»",
            SUNROOF,
            intent.action.propertyId,
        )
        assertNotEquals(
            "«$phrase» trunk via «${intent.matchedAlias}»",
            TRUNK,
            intent.action.propertyId,
        )
        assertNotEquals("«$phrase» open_main_screen", "open_main_screen", intent.action.type)
    }

    private fun assertClarify(phrase: String, propertyId: Int) {
        val intent = resolve(phrase)
        if (intent !is VoiceIntent.InvokeAction || intent.action.propertyId != propertyId) return
        val plan = VoiceInvokePlanner.plan(phrase, intent.action, catalog)
        assertTrue("«$phrase» silently planned $plan", plan is VoiceInvokePlanner.Plan.Fail)
    }

    private fun assertHoldsThemeAndDrive(phrase: String, message: String) {
        val intent = resolve(phrase)
        assertTrue("«$phrase» → $intent", intent is VoiceIntent.Clarify)
        assertEquals(message, (intent as VoiceIntent.Clarify).message)
        val hu = catalog.actionTypes.first { it.actionType == "set_hu_day_night_theme" }
        val theme = VoiceInvokePlanner.plan(phrase, hu, catalog)
        assertTrue("«$phrase» theme $theme", theme is VoiceInvokePlanner.Plan.Fail)
        val drive = catalog.actionTypes.first { it.propertyId == DRIVE }
        val mode = VoiceInvokePlanner.plan(phrase, drive, catalog)
        assertTrue("«$phrase» drive $mode", mode is VoiceInvokePlanner.Plan.Fail)
    }

    private fun assertDriveMode(phrase: String, source: ApiCatalog, value: Int) {
        val intent = resolve(phrase, source)
        assertTrue("«$phrase» → $intent", intent is VoiceIntent.InvokeAction)
        intent as VoiceIntent.InvokeAction
        assertEquals("«$phrase» via «${intent.matchedAlias}»", DRIVE, intent.action.propertyId)
        val plan = VoiceInvokePlanner.plan(phrase, intent.action, source)
        assertTrue("«$phrase» plan $plan", plan is VoiceInvokePlanner.Plan.Immediate)
        assertEquals(value, (plan as VoiceInvokePlanner.Plan.Immediate).payload.getInt("value"))
    }

    private fun assertThemePlanFails(phrase: String, hu: CatalogAction, source: ApiCatalog) {
        val theme = VoiceInvokePlanner.plan(phrase, hu, source)
        assertTrue("«$phrase» theme $theme", theme is VoiceInvokePlanner.Plan.Fail)
    }

    private fun assertMediaPlay(phrase: String, source: ApiCatalog) {
        val intent = resolve(phrase, source)
        assertTrue("«$phrase» → $intent", intent is VoiceIntent.InvokeAction)
        intent as VoiceIntent.InvokeAction
        assertEquals("media_play", intent.action.actionType)
        val plan = VoiceInvokePlanner.plan(phrase, intent.action, source)
        assertTrue("«$phrase» plan $plan", plan is VoiceInvokePlanner.Plan.Immediate)
    }

    private fun assertImmediate(
        phrase: String,
        propertyId: Int,
        value: Any,
        source: ApiCatalog = catalog,
    ) {
        val intent = resolve(phrase, source)
        assertTrue("«$phrase» → $intent", intent is VoiceIntent.InvokeAction)
        intent as VoiceIntent.InvokeAction
        assertEquals("«$phrase» property via «${intent.matchedAlias}»", propertyId, intent.action.propertyId)
        val plan = VoiceInvokePlanner.plan(phrase, intent.action, source)
        assertTrue("«$phrase» plan $plan", plan is VoiceInvokePlanner.Plan.Immediate)
        plan as VoiceInvokePlanner.Plan.Immediate
        when (value) {
            is Int -> assertEquals(value, plan.payload.getInt("value"))
            is String -> assertEquals(value, plan.payload.getString("value"))
            else -> assertEquals(value, plan.payload.get("value"))
        }
    }

    private val windowWrite = CatalogWriteSchema(
        kind = CatalogWriteSchema.KIND_OPTIONS,
        options = listOf(
            CatalogWriteOption("0%", "close"),
            CatalogWriteOption("20%", "vent"),
            CatalogWriteOption("100%", "open"),
        ),
    )

    /** Rear-left is first so a tie used to open that glass. */
    private val windows = ApiCatalog(
        catalogVersion = 4,
        signals = emptyList(),
        actionTypes = listOf(
            command(
                propertyId = REAR_LEFT,
                label = "Стекло заднее левое",
                aliases = listOf("заднее левое окно", "заднее левое стекло"),
                signalId = "window_rear_left",
                write = windowWrite,
            ),
            command(
                propertyId = REAR_RIGHT,
                label = "Стекло заднее правое",
                aliases = listOf("заднее правое окно", "заднее правое стекло"),
                signalId = "window_rear_right",
                write = windowWrite,
            ),
            command(
                propertyId = FRONT_LEFT,
                label = "Стекло переднее левое",
                aliases = listOf("окно водителя", "стекло водителя"),
                signalId = "window_front_left",
                write = windowWrite,
            ),
            command(
                propertyId = FRONT_RIGHT,
                label = "Стекло переднее правое",
                aliases = listOf("окно пассажира", "стекло пассажира"),
                signalId = "window_front_right",
                write = windowWrite,
            ),
            command(
                propertyId = ALL_WINDOWS,
                label = "Все стёкла",
                aliases = listOf("окна", "стекла", "все окна"),
                signalId = "window_pos",
                write = windowWrite,
            ),
            command(
                propertyId = SUNROOF,
                label = "Люк",
                aliases = listOf("люк", "открой люк", "закрой люк"),
                signalId = "sunroof",
                write = windowWrite,
            ),
            command(
                propertyId = TRUNK,
                label = "Электропривод багажника",
                aliases = listOf("багажник", "открой багажник", "закрой багажник"),
                signalId = null,
                write = CatalogWriteSchema(
                    kind = CatalogWriteSchema.KIND_PULSE,
                    options = listOf(
                        CatalogWriteOption("open", "open"),
                        CatalogWriteOption("close", "close"),
                    ),
                ),
                operations = listOf("trunk_pulse"),
            ),
        ),
    )

    private fun resolve(phrase: String, source: ApiCatalog = catalog): VoiceIntent =
        PhraseIntentResolver.resolve(
            phrase = phrase,
            catalog = source,
            automations = emptyList(),
            localEnabled = true,
            classifier = NgramLocalIntentClassifier(),
            aliases = AliasNluMatcher(),
        ).intent

    private val binary = CatalogWriteSchema(
        kind = CatalogWriteSchema.KIND_BINARY,
        options = listOf(
            CatalogWriteOption("off", "off"),
            CatalogWriteOption("on", "on"),
        ),
    )

    private val catalog = ApiCatalog(
        catalogVersion = 4,
        signals = listOf(
            signal("esp_off", "Отключение ESP (стабилизация)", listOf("отключение esp")),
            signal("sunroof", "Люк", listOf("люк", "состояние люка")),
            signal("trunk_door", "Багажник", listOf("багажник", "дверь багажника")),
            signal("window_front_left", "Стекло переднее левое", listOf("окно водителя", "стекло водителя")),
            signal("headlight_mode", "Режим фар", listOf("режим фар", "свет фар", "фары")),
            signal("drl", "Дневные ходовые огни", listOf("дневные ходовые огни", "ходовые огни")),
            signal("high_beam", "Дальний свет", listOf("дальний свет", "дальний")),
            signal("las_mode", "Режим удержания полосы", listOf("режим удержания полосы")),
            signal(
                "steering_wheel_heat",
                "Обогрев руля",
                listOf("подогрев руля", "обогрев руля", "руль греется"),
            ),
            signal(
                "front_left_seat_mode",
                "Левое переднее сиденье",
                listOf(
                    "сиденье водителя",
                    "подогрев водителя",
                    "вентиляция водителя",
                    "подогрев сиденья",
                    "обогрев сиденья",
                ),
            ),
            signal(
                "front_right_seat_mode",
                "Правое переднее сиденье",
                listOf(
                    "сиденье пассажира",
                    "подогрев пассажира",
                    "обогрев сиденья пассажира",
                ),
            ),
            signal(
                "rear_left_seat_mode",
                "Левое заднее сиденье",
                listOf("заднее левое сиденье", "подогрев заднего левого сиденья"),
            ),
            signal(
                "rear_right_seat_mode",
                "Правое заднее сиденье",
                listOf("заднее правое сиденье", "подогрев заднего правого сиденья"),
            ),
            signal(
                "hvac_fan_speed",
                "Скорость вентилятора",
                listOf("вентилятор", "скорость обдува"),
            ),
            signal(
                "hvac_auto",
                "Автоматический режим климата",
                listOf("авто климат", "климат авто", "режим авто климата"),
            ),
            signal(
                "hvac_power",
                "Управление кондиционером",
                listOf("кондиционер", "климат"),
            ),
            signal("door_front_left", "Дверь: передняя левая", listOf("дверь водителя")),
            signal("app_theme", "Тема приложения: сейчас", listOf("тема приложения сейчас")),
        ),
        actionTypes = listOf(
            command(
                propertyId = ESP,
                label = "Отключение ESP (стабилизация)",
                aliases = listOf("отключение esp"),
                signalId = "esp_off",
                write = binary,
            ),
            command(
                propertyId = SUNROOF,
                label = "Люк",
                aliases = listOf("люк", "открой люк", "закрой люк"),
                signalId = "sunroof",
                write = CatalogWriteSchema(
                    kind = CatalogWriteSchema.KIND_OPTIONS,
                    options = listOf(
                        CatalogWriteOption("0%", 1),
                        CatalogWriteOption("10%", 2),
                        CatalogWriteOption("100%", 11),
                        CatalogWriteOption("tilt", 12),
                    ),
                ),
            ),
            command(
                propertyId = TRUNK,
                label = "Электропривод багажника",
                aliases = listOf("багажник", "открой багажник", "закрой багажник"),
                signalId = null,
                write = CatalogWriteSchema(
                    kind = CatalogWriteSchema.KIND_PULSE,
                    options = listOf(
                        CatalogWriteOption("open", "open"),
                        CatalogWriteOption("close", "close"),
                    ),
                ),
                operations = listOf("trunk_pulse"),
            ),
            CatalogAction(
                type = "can_command",
                bus = "vehicle",
                propertyId = WINDOW,
                label = "Стёкла",
                safety = "confirm",
                voiceAliasesRu = listOf("окна", "стёкла", "все окна", "открой окна"),
            ),
            command(
                propertyId = LIGHT,
                label = "Режим фар",
                aliases = listOf("фары", "свет", "режим фар"),
                signalId = "headlight_mode",
                write = CatalogWriteSchema(
                    kind = CatalogWriteSchema.KIND_OPTIONS,
                    options = listOf(
                        CatalogWriteOption("AUTO", 1),
                        CatalogWriteOption("PARK", 2),
                        CatalogWriteOption("LOW", 3),
                        CatalogWriteOption("OFF", 4),
                    ),
                ),
            ),
            command(
                propertyId = BEAM_HEIGHT,
                label = "Высота ближнего света",
                aliases = listOf("высота ближнего света"),
                signalId = "low_beam_height",
                write = CatalogWriteSchema(
                    kind = CatalogWriteSchema.KIND_NUMBER,
                    min = 1.0,
                    max = 4.0,
                    step = 1.0,
                ),
            ),
            command(
                propertyId = LAS,
                label = "Режим удержания полосы",
                aliases = listOf("режим удержания полосы"),
                signalId = "las_mode",
                write = CatalogWriteSchema(
                    kind = CatalogWriteSchema.KIND_OPTIONS,
                    options = listOf(
                        CatalogWriteOption("ldw", 1),
                        CatalogWriteOption("lka", 2),
                        CatalogWriteOption("off", 3),
                    ),
                ),
            ),
            command(
                propertyId = STEER,
                label = "Обогрев руля",
                aliases = listOf("обогрев руля", "подогрев руля"),
                signalId = "steering_wheel_heat",
                write = binary,
            ),
            command(
                propertyId = DRIVE,
                label = "Режим движения",
                aliases = listOf(
                    "режим езды",
                    "драйв мод",
                    "спорт режим",
                    "эко режим",
                    "спорт",
                    "режим снег",
                    "снежный режим",
                    "режим песок",
                    "режим грязь",
                ),
                signalId = "drive_mode",
                write = CatalogWriteSchema(
                    kind = CatalogWriteSchema.KIND_OPTIONS,
                    options = listOf(
                        CatalogWriteOption("ECO", 2),
                        CatalogWriteOption("NOR", 0),
                        CatalogWriteOption("SPT", 1),
                        CatalogWriteOption("SNOW", 3),
                        CatalogWriteOption("SAND", 5),
                        CatalogWriteOption("MUD", 4),
                    ),
                ),
            ),
            command(
                propertyId = AUTO_VENT,
                label = "Автоматическая вентиляция",
                aliases = listOf("автоматическая вентиляция"),
                signalId = "hvac_auto_ventilation",
                write = binary,
            ),
            command(
                propertyId = HVAC_AUTO,
                label = "Автоматический режим климата",
                aliases = listOf("авто климат", "климат авто"),
                signalId = "hvac_auto",
                write = binary,
            ),
            command(
                propertyId = HVAC_POWER,
                label = "Управление кондиционером",
                aliases = listOf("кондиционер", "включи климат", "выключи климат"),
                signalId = "hvac_power",
                write = binary,
            ),
            command(
                propertyId = FAN,
                label = "Скорость вентилятора",
                aliases = listOf("вентилятор", "обдув", "скорость вентилятора"),
                signalId = "hvac_fan_speed",
                write = CatalogWriteSchema(
                    kind = CatalogWriteSchema.KIND_NUMBER,
                    min = 0.0,
                    max = 8.0,
                    step = 1.0,
                ),
            ),
            command(
                propertyId = BLOW,
                label = "Направление обдува",
                aliases = listOf(
                    "направление обдува",
                    "обдув на стекло",
                    "обдув в ноги",
                    "обдув в лицо",
                ),
                signalId = "hvac_fan_direction",
                write = CatalogWriteSchema(
                    kind = CatalogWriteSchema.KIND_OPTIONS,
                    options = listOf(
                        CatalogWriteOption("face", 1),
                        CatalogWriteOption("foot", 2),
                        CatalogWriteOption("face_foot", 3),
                    ),
                ),
            ),
            command(
                propertyId = SEAT,
                label = "Левое переднее сиденье",
                aliases = listOf(
                    "подогрев сиденья водителя",
                    "сиденье водителя",
                    "подогрев сиденья",
                    "обогрев сиденья",
                    "вентиляция сиденья",
                    "вентиляция сиденья водителя",
                ),
                signalId = "front_left_seat_mode",
                write = CatalogWriteSchema(
                    kind = CatalogWriteSchema.KIND_OPTIONS,
                    options = listOf(
                        CatalogWriteOption("off", 1),
                        CatalogWriteOption("heat_1", 2),
                        CatalogWriteOption("heat_2", 3),
                        CatalogWriteOption("heat_3", 4),
                        CatalogWriteOption("vent_1", 5),
                        CatalogWriteOption("vent_2", 6),
                        CatalogWriteOption("vent_3", 7),
                    ),
                ),
            ),
            command(
                propertyId = PASSENGER_SEAT,
                label = "Правое переднее сиденье",
                aliases = listOf(
                    "подогрев сиденья пассажира",
                    "обогрев сиденья пассажира",
                    "сиденье пассажира",
                    "вентиляция сиденья пассажира",
                    "подогрев правого сиденья",
                    "обогрев правого сиденья",
                    "подогрев переднего правого сиденья",
                ),
                signalId = "front_right_seat_mode",
                write = CatalogWriteSchema(
                    kind = CatalogWriteSchema.KIND_OPTIONS,
                    options = listOf(
                        CatalogWriteOption("off", 1),
                        CatalogWriteOption("heat_1", 2),
                        CatalogWriteOption("heat_2", 3),
                        CatalogWriteOption("heat_3", 4),
                        CatalogWriteOption("vent_1", 5),
                        CatalogWriteOption("vent_2", 6),
                        CatalogWriteOption("vent_3", 7),
                    ),
                ),
            ),
            command(
                propertyId = REAR_LEFT_SEAT,
                label = "Левое заднее сиденье",
                aliases = listOf(
                    "подогрев заднего левого сиденья",
                    "подогрев левого заднего сиденья",
                    "обогрев заднего левого сиденья",
                    "обогрев левого заднего сиденья",
                ),
                signalId = "rear_left_seat_mode",
                write = CatalogWriteSchema(
                    kind = CatalogWriteSchema.KIND_OPTIONS,
                    options = listOf(
                        CatalogWriteOption("off", 1),
                        CatalogWriteOption("heat_1", 2),
                        CatalogWriteOption("heat_2", 3),
                        CatalogWriteOption("heat_3", 4),
                    ),
                ),
            ),
            command(
                propertyId = REAR_RIGHT_SEAT,
                label = "Правое заднее сиденье",
                aliases = listOf(
                    "подогрев заднего правого сиденья",
                    "подогрев правого заднего сиденья",
                    "обогрев заднего правого сиденья",
                ),
                signalId = "rear_right_seat_mode",
                write = CatalogWriteSchema(
                    kind = CatalogWriteSchema.KIND_OPTIONS,
                    options = listOf(
                        CatalogWriteOption("off", 1),
                        CatalogWriteOption("heat_1", 2),
                        CatalogWriteOption("heat_2", 3),
                        CatalogWriteOption("heat_3", 4),
                    ),
                ),
            ),
            CatalogAction(
                type = "builtin",
                actionType = "enable_head_unit_auto_theme",
                label = "Автотема ГУ",
                safety = "safe",
                voiceAliasesRu = listOf("Автотема ГУ"),
            ),
            CatalogAction(
                type = "builtin",
                actionType = "toggle_app_day_night_theme",
                label = "Переключить тему приложения",
                safety = "safe",
                voiceAliasesRu = listOf("переключить тему", "смени тему", "тема приложения"),
            ),
            CatalogAction(
                type = "builtin",
                actionType = "set_hu_day_night_theme",
                label = "Тема ГУ день/ночь",
                safety = "safe",
                voiceAliasesRu = listOf("тема гу", "ночная тема", "дневная тема"),
            ),
            CatalogAction(
                type = "builtin",
                actionType = "media_play",
                label = "Воспроизведение",
                safety = "safe",
                voiceAliasesRu = listOf("играй", "плей", "продолжи", "включи музыку"),
            ),
            CatalogAction(
                type = "builtin",
                actionType = "media_play_pause",
                label = "Пауза или воспроизведение",
                safety = "safe",
                voiceAliasesRu = listOf(
                    "пауза",
                    "стоп",
                    "плей пауза",
                    "останови музыку",
                    "выключи музыку",
                ),
            ),
            CatalogAction(
                type = "open_main_screen",
                safety = "safe",
                voiceAliasesRu = listOf(
                    "открой экран",
                    "главный экран",
                    "открой вкладку",
                    "открой монитор",
                ),
            ),
        ),
    )

    private fun signal(id: String, label: String, aliases: List<String>): CatalogSignal =
        CatalogSignal(
            id = id,
            label = label,
            unit = "",
            valueType = "state",
            sources = listOf("head_unit"),
            voiceAliasesRu = aliases,
        )

    private fun command(
        propertyId: Int,
        label: String,
        aliases: List<String>,
        signalId: String?,
        write: CatalogWriteSchema,
        operations: List<String> = listOf("set"),
    ): CatalogAction =
        CatalogAction(
            type = "can_command",
            bus = "vehicle",
            propertyId = propertyId,
            label = label,
            safety = "confirm",
            voiceAliasesRu = aliases,
            operations = operations,
            signalId = signalId,
            write = write,
        )

    private companion object {
        const val ESP = 144
        const val SUNROOF = 45
        const val TRUNK = 134
        const val WINDOW = 40
        const val LIGHT = 135
        const val BEAM_HEIGHT = 31
        const val LAS = 17
        const val STEER = 188
        const val HVAC_AUTO = 110
        const val HVAC_POWER = 36
        const val DRIVE = 70
        /** Real cabin fan speed (HVAC_FAN_SPEED). */
        const val FAN = 38
        const val AUTO_VENT = 141
        const val BLOW = 92
        const val SEAT = 138
        const val PASSENGER_SEAT = 139
        const val REAR_LEFT_SEAT = 318
        const val REAR_RIGHT_SEAT = 319
        const val FRONT_LEFT = 56
        const val FRONT_RIGHT = 55
        const val REAR_LEFT = 58
        const val REAR_RIGHT = 57
        const val ALL_WINDOWS = 47
    }
}
