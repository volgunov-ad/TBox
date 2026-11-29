package vad.dashing.voice.nlu

import org.junit.Assert.assertEquals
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
import vad.dashing.voice.api.SignalReading

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class VoiceInvokePlannerTest {
    private val hvacTemp = CatalogAction(
        type = "can_command",
        bus = "vehicle",
        propertyId = 37,
        label = "Температура климата",
        voiceAliasesRu = listOf("потеплее", "похолоднее"),
        operations = listOf("set"),
        signalId = "hvac_temperature_left",
        write = CatalogWriteSchema(
            kind = CatalogWriteSchema.KIND_NUMBER,
            options = listOf(
                CatalogWriteOption("22.0", 220),
                CatalogWriteOption("22.5", 225),
                CatalogWriteOption("23.0", 230),
            ),
            min = 15.5,
            max = 32.5,
            step = 0.5,
            unit = "°C",
        ),
    )

    private val hvacPower = CatalogAction(
        type = "can_command",
        bus = "vehicle",
        propertyId = 188,
        label = "Климат",
        voiceAliasesRu = listOf("включи климат", "выключи климат"),
        operations = listOf("set", "toggle"),
        signalId = "hvac_power",
        write = CatalogWriteSchema(
            kind = CatalogWriteSchema.KIND_BINARY,
            options = listOf(
                CatalogWriteOption("off", "off"),
                CatalogWriteOption("on", "on"),
            ),
        ),
    )

    private val volume = CatalogAction(
        type = "builtin",
        actionType = "set_media_volume",
        label = "Громкость медиа",
        voiceAliasesRu = listOf("тише", "громче"),
        write = CatalogWriteSchema(
            kind = CatalogWriteSchema.KIND_NUMBER,
            options = emptyList(),
            min = 0.0,
            max = 31.0,
            step = 1.0,
        ),
    )

    private val catalog = ApiCatalog(
        catalogVersion = 4,
        signals = listOf(
            CatalogSignal(
                id = "hvac_temperature_left",
                label = "Температура слева",
                unit = "°C",
                valueType = "number",
                sources = listOf("head_unit"),
                voiceAliasesRu = emptyList(),
            ),
            CatalogSignal(
                id = "hu_media_volume",
                label = "Громкость медиа",
                unit = "",
                valueType = "number",
                sources = listOf("app"),
                voiceAliasesRu = emptyList(),
            ),
        ),
        actionTypes = listOf(hvacTemp, hvacPower, volume),
    )

    @Test
    fun warmerNeedsSignalThenInvokesRaw() {
        val plan = VoiceInvokePlanner.plan("потеплее", hvacTemp, catalog)
        assertTrue(plan is VoiceInvokePlanner.Plan.NeedsSignal)
        plan as VoiceInvokePlanner.Plan.NeedsSignal
        assertEquals("hvac_temperature_left", plan.signalId)
        val payload = plan.apply(
            SignalReading("hvac_temperature_left", true, "number", 22.0),
        ).getOrThrow()
        assertEquals("can_command", payload.getString("type"))
        assertEquals(225, payload.getInt("value"))
        assertEquals("set", payload.getString("operation"))
    }

    @Test
    fun climateOnImmediate() {
        val plan = VoiceInvokePlanner.plan("включи климат", hvacPower, catalog)
        assertTrue(plan is VoiceInvokePlanner.Plan.Immediate)
        plan as VoiceInvokePlanner.Plan.Immediate
        assertEquals("on", plan.payload.getString("value"))
    }

    @Test
    fun quieterNeedsVolumeSignal() {
        val plan = VoiceInvokePlanner.plan("тише", volume, catalog)
        assertTrue(plan is VoiceInvokePlanner.Plan.NeedsSignal)
        plan as VoiceInvokePlanner.Plan.NeedsSignal
        assertEquals("hu_media_volume", plan.signalId)
        val payload = plan.apply(
            SignalReading("hu_media_volume", true, "number", 12),
        ).getOrThrow()
        assertEquals("builtin", payload.getString("type"))
        assertEquals("set_media_volume", payload.getString("actionType"))
        assertEquals(11, payload.getInt("intValue"))
    }

    @Test
    fun absoluteVolumeImmediate() {
        val plan = VoiceInvokePlanner.plan("громкость 18", volume, catalog)
        assertTrue(plan is VoiceInvokePlanner.Plan.Immediate)
        plan as VoiceInvokePlanner.Plan.Immediate
        assertEquals(18, plan.payload.getInt("intValue"))
    }

    @Test
    fun wifiOnUsesBoolValue() {
        val wifi = CatalogAction(
            type = "builtin",
            actionType = "wifi_set_enabled",
            voiceAliasesRu = listOf("включи вайфай"),
            signalId = "wifi_enabled",
            write = CatalogWriteSchema(
                kind = CatalogWriteSchema.KIND_BINARY,
                options = listOf(
                    CatalogWriteOption("off", "off"),
                    CatalogWriteOption("on", "on"),
                ),
            ),
        )
        val plan = VoiceInvokePlanner.plan("включи вайфай", wifi, catalog)
        assertTrue(plan is VoiceInvokePlanner.Plan.Immediate)
        plan as VoiceInvokePlanner.Plan.Immediate
        assertEquals(true, plan.payload.getBoolean("boolValue"))
    }

    @Test
    fun cruiseNudgeRelativeWithoutSignal() {
        val nudge = CatalogAction(
            type = "builtin",
            actionType = "cruise_nudge",
            voiceAliasesRu = listOf("круиз плюс"),
            write = CatalogWriteSchema(
                kind = CatalogWriteSchema.KIND_NUMBER,
                options = emptyList(),
                min = -1.0,
                max = 1.0,
                step = 1.0,
            ),
        )
        val plan = VoiceInvokePlanner.plan("круиз плюс", nudge, catalog)
        assertTrue(plan is VoiceInvokePlanner.Plan.Immediate)
        plan as VoiceInvokePlanner.Plan.Immediate
        assertEquals(1, plan.payload.getInt("intValue"))
    }

    @Test
    fun slotOverrideSkipsPhrase() {
        val plan = VoiceInvokePlanner.plan(
            phrase = "что угодно",
            action = volume,
            catalog = catalog,
            slotOverride = VoiceSlotParser.Slot.AbsoluteNumber(20.0),
        )
        assertTrue(plan is VoiceInvokePlanner.Plan.Immediate)
        plan as VoiceInvokePlanner.Plan.Immediate
        assertEquals(20, plan.payload.getInt("intValue"))
    }

    @Test
    fun windowOpenCloseAndPercent() {
        val windows = CatalogAction(
            type = "can_command",
            bus = "vehicle",
            propertyId = 40,
            label = "Окна",
            voiceAliasesRu = listOf("окно"),
            operations = listOf("set"),
            signalId = "window_pos",
            write = CatalogWriteSchema(
                kind = CatalogWriteSchema.KIND_OPTIONS,
                options = listOf(
                    CatalogWriteOption("0%", "close"),
                    CatalogWriteOption("10%", "vent"),
                    CatalogWriteOption("50%", "comfort"),
                    CatalogWriteOption("100%", "open"),
                ),
            ),
        )
        val open = VoiceInvokePlanner.plan("открой окно", windows, catalog)
        assertTrue(open is VoiceInvokePlanner.Plan.Immediate)
        assertEquals("open", (open as VoiceInvokePlanner.Plan.Immediate).payload.getString("value"))
        val close = VoiceInvokePlanner.plan("закрой окно", windows, catalog)
        assertEquals("close", (close as VoiceInvokePlanner.Plan.Immediate).payload.getString("value"))
        val half = VoiceInvokePlanner.plan("окно 50", windows, catalog)
        assertEquals("comfort", (half as VoiceInvokePlanner.Plan.Immediate).payload.getString("value"))
        val vent = VoiceInvokePlanner.plan(
            "приоткрой окно",
            windows,
            catalog,
            slotOverride = VoiceSlotParser.Slot.Option("vent"),
        )
        assertEquals("vent", (vent as VoiceInvokePlanner.Plan.Immediate).payload.getString("value"))
        val percent = VoiceInvokePlanner.plan(
            "приоткрой окно",
            windows.copy(
                write = windows.write!!.copy(
                    options = windows.write.options + CatalogWriteOption("20%", "vent"),
                ),
            ),
            catalog,
            slotOverride = VoiceSlotParser.Slot.Option("20%"),
        )
        assertEquals("vent", (percent as VoiceInvokePlanner.Plan.Immediate).payload.getString("value"))
        val noSlot = VoiceInvokePlanner.plan("окно чуть", windows, catalog)
        assertTrue(noSlot is VoiceInvokePlanner.Plan.Fail)
        val withWindow = catalog.copy(
            signals = catalog.signals + CatalogSignal(
                id = "window_pos",
                label = "Окна",
                unit = "%",
                valueType = "state",
                sources = listOf("head_unit"),
                voiceAliasesRu = emptyList(),
            ),
        )
        val warmer = VoiceInvokePlanner.plan("потеплее", windows, withWindow)
        assertTrue(warmer is VoiceInvokePlanner.Plan.NeedsSignal)
        val payload = (warmer as VoiceInvokePlanner.Plan.NeedsSignal).apply(
            SignalReading("window_pos", true, "state", "10%"),
        ).getOrThrow()
        assertEquals("comfort", payload.getString("value"))
    }

    @Test
    fun seatHeatOnOff() {
        val seat = CatalogAction(
            type = "can_command",
            bus = "vehicle",
            propertyId = 41,
            label = "Сиденье водителя",
            voiceAliasesRu = listOf("подогрев водителя"),
            operations = listOf("set"),
            signalId = "front_left_seat_mode",
            write = CatalogWriteSchema(
                kind = CatalogWriteSchema.KIND_OPTIONS,
                options = listOf(
                    CatalogWriteOption("off", 1),
                    CatalogWriteOption("heat_1", 2),
                    CatalogWriteOption("heat_2", 3),
                    CatalogWriteOption("heat_3", 4),
                ),
            ),
        )
        val on = VoiceInvokePlanner.plan("включи подогрев", seat, catalog)
        assertTrue(on is VoiceInvokePlanner.Plan.Immediate)
        assertEquals(2, (on as VoiceInvokePlanner.Plan.Immediate).payload.getInt("value"))
        val off = VoiceInvokePlanner.plan("выключи подогрев", seat, catalog)
        assertEquals(1, (off as VoiceInvokePlanner.Plan.Immediate).payload.getInt("value"))
        val fromTool = VoiceInvokePlanner.plan(
            "включи подогрев",
            seat,
            catalog,
            slotOverride = VoiceSlotParser.Slot.AbsoluteNumber(3.0),
        )
        assertEquals(4, (fromTool as VoiceInvokePlanner.Plan.Immediate).payload.getInt("value"))
    }

    @Test
    fun driveMode_sportAndEcoAreDifferentValues() {
        val drive = CatalogAction(
            type = "can_command",
            bus = "vehicle",
            propertyId = 70,
            label = "Режим вождения",
            safety = "confirm",
            voiceAliasesRu = listOf("режим вождения"),
            operations = listOf("set"),
            write = CatalogWriteSchema(
                kind = CatalogWriteSchema.KIND_OPTIONS,
                options = listOf(
                    CatalogWriteOption("ECO", 2),
                    CatalogWriteOption("NOR", 0),
                    CatalogWriteOption("SPT", 1),
                    CatalogWriteOption("SNOW", 3),
                ),
            ),
        )
        val sport = VoiceInvokePlanner.plan("включи спорт режим", drive, catalog)
        assertEquals(1, (sport as VoiceInvokePlanner.Plan.Immediate).payload.getInt("value"))
        val eco = VoiceInvokePlanner.plan("включи эко режим", drive, catalog)
        assertEquals(2, (eco as VoiceInvokePlanner.Plan.Immediate).payload.getInt("value"))
        val steering = VoiceInvokePlanner.plan("спорт режим руля", drive, catalog)
        assertTrue(steering is VoiceInvokePlanner.Plan.Fail)
        val phrases = listOf(
            "переключи на спорт" to 1,
            "поставь спорт режим" to 1,
            "переключи режим движения на спорт" to 1,
            "смени режим на эко" to 2,
            "хочу спорт режим" to 1,
            "поставь режим снег" to 3,
            "включи спорт" to 1,
            "спорт режим" to 1,
        )
        for ((phrase, value) in phrases) {
            val plan = VoiceInvokePlanner.plan(phrase, drive, catalog)
            assertTrue("«$phrase» plan $plan", plan is VoiceInvokePlanner.Plan.Immediate)
            assertEquals(value, (plan as VoiceInvokePlanner.Plan.Immediate).payload.getInt("value"))
        }
    }

    @Test
    fun seatVentAndHeat_areNotTheFirstOption() {
        val seat = CatalogAction(
            type = "can_command",
            bus = "vehicle",
            propertyId = 41,
            label = "Сиденье водителя",
            safety = "confirm",
            voiceAliasesRu = listOf("сиденье"),
            operations = listOf("set"),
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
        )
        val vent = VoiceInvokePlanner.plan("включи вентиляцию сиденья", seat, catalog)
        assertEquals(5, (vent as VoiceInvokePlanner.Plan.Immediate).payload.getInt("value"))
        val heat = VoiceInvokePlanner.plan("включи подогрев сиденья", seat, catalog)
        assertEquals(2, (heat as VoiceInvokePlanner.Plan.Immediate).payload.getInt("value"))
        val heat3 = VoiceInvokePlanner.plan("включи подогрев на три", seat, catalog)
        assertEquals(4, (heat3 as VoiceInvokePlanner.Plan.Immediate).payload.getInt("value"))
        val spoken = VoiceInvokePlanner.plan("подогрев сиденья на три", seat, catalog)
        assertEquals(4, (spoken as VoiceInvokePlanner.Plan.Immediate).payload.getInt("value"))
        val vent2 = VoiceInvokePlanner.plan("включи вентиляцию на два", seat, catalog)
        assertEquals(6, (vent2 as VoiceInvokePlanner.Plan.Immediate).payload.getInt("value"))
        val plainOn = VoiceInvokePlanner.plan("включи сиденье", seat, catalog)
        assertTrue(plainOn is VoiceInvokePlanner.Plan.Fail)
        val off = VoiceInvokePlanner.plan("выключи вентиляцию сиденья", seat, catalog)
        assertEquals(1, (off as VoiceInvokePlanner.Plan.Immediate).payload.getInt("value"))
        val withSeat = catalog.copy(
            signals = catalog.signals + CatalogSignal(
                id = "front_left_seat_mode",
                label = "Сиденье",
                unit = "",
                valueType = "state",
                sources = listOf("head_unit"),
                voiceAliasesRu = emptyList(),
            ),
        )
        val bareWarmer = VoiceInvokePlanner.plan("потеплее", seat, withSeat)
        assertTrue(bareWarmer is VoiceInvokePlanner.Plan.Fail)
        val topped = VoiceInvokePlanner.plan("подогрев сиденья потеплее", seat, withSeat)
        assertTrue(topped is VoiceInvokePlanner.Plan.NeedsSignal)
        val payload = (topped as VoiceInvokePlanner.Plan.NeedsSignal).apply(
            SignalReading("front_left_seat_mode", true, "state", "heat_3"),
        ).getOrThrow()
        assertEquals(4, payload.getInt("value"))
    }

    @Test
    fun blowDirection_faceAndLegs() {
        val blow = CatalogAction(
            type = "can_command",
            bus = "vehicle",
            propertyId = 90,
            label = "Направление обдува",
            voiceAliasesRu = listOf("обдув"),
            operations = listOf("set"),
            write = CatalogWriteSchema(
                kind = CatalogWriteSchema.KIND_OPTIONS,
                options = listOf(
                    CatalogWriteOption("foot", 2),
                    CatalogWriteOption("face", 1),
                    CatalogWriteOption("face_foot", 3),
                ),
            ),
        )
        val face = VoiceInvokePlanner.plan("включи обдув в лицо", blow, catalog)
        assertEquals(1, (face as VoiceInvokePlanner.Plan.Immediate).payload.getInt("value"))
        val legs = VoiceInvokePlanner.plan("включи обдув в ноги", blow, catalog)
        assertEquals(2, (legs as VoiceInvokePlanner.Plan.Immediate).payload.getInt("value"))
        val both = VoiceInvokePlanner.plan("включи обдув на лицо и ноги", blow, catalog)
        assertEquals(3, (both as VoiceInvokePlanner.Plan.Immediate).payload.getInt("value"))
    }

    @Test
    fun fanSpeed_binaryCuePlusNumberIsAbsolute() {
        val fan = CatalogAction(
            type = "can_command",
            bus = "vehicle",
            propertyId = 91,
            label = "Скорость обдува",
            voiceAliasesRu = listOf("обдув"),
            operations = listOf("set"),
            write = CatalogWriteSchema(
                kind = CatalogWriteSchema.KIND_NUMBER,
                min = 0.0,
                max = 8.0,
                step = 1.0,
            ),
        )
        val spoken = VoiceInvokePlanner.plan("включи обдув на три", fan, catalog)
        assertEquals(3, (spoken as VoiceInvokePlanner.Plan.Immediate).payload.getInt("value"))
        val digits = VoiceInvokePlanner.plan("включи обдув на 3", fan, catalog)
        assertEquals(3, (digits as VoiceInvokePlanner.Plan.Immediate).payload.getInt("value"))
        val offOnly = VoiceInvokePlanner.plan("выключи обдув", fan, catalog)
        assertTrue(offOnly is VoiceInvokePlanner.Plan.Fail)
    }

    @Test
    fun optionSlotOverride_sportFaceAndHeat() {
        val drive = CatalogAction(
            type = "can_command",
            bus = "vehicle",
            propertyId = 70,
            label = "Режим вождения",
            voiceAliasesRu = listOf("режим"),
            operations = listOf("set"),
            write = CatalogWriteSchema(
                kind = CatalogWriteSchema.KIND_OPTIONS,
                options = listOf(
                    CatalogWriteOption("ECO", 2),
                    CatalogWriteOption("SPT", 1),
                ),
            ),
        )
        val sport = VoiceInvokePlanner.plan(
            "режим",
            drive,
            catalog,
            slotOverride = VoiceSlotParser.Slot.Option("sport"),
        )
        assertEquals(1, (sport as VoiceInvokePlanner.Plan.Immediate).payload.getInt("value"))
        val seat = CatalogAction(
            type = "can_command",
            bus = "vehicle",
            propertyId = 41,
            label = "Сиденье",
            voiceAliasesRu = listOf("сиденье"),
            operations = listOf("set"),
            write = CatalogWriteSchema(
                kind = CatalogWriteSchema.KIND_OPTIONS,
                options = listOf(
                    CatalogWriteOption("off", 1),
                    CatalogWriteOption("heat_1", 2),
                    CatalogWriteOption("vent_1", 5),
                ),
            ),
        )
        val heat = VoiceInvokePlanner.plan(
            "включи подогрев сиденья",
            seat,
            catalog,
            slotOverride = VoiceSlotParser.Slot.Option("heat_1"),
        )
        assertEquals(2, (heat as VoiceInvokePlanner.Plan.Immediate).payload.getInt("value"))
    }

    @Test
    fun laneMode_keepSelectsLkaNotFirstOption() {
        val lane = optionsAction(
            propertyId = 17,
            label = "Режим удержания полосы",
            options = listOf(
                CatalogWriteOption("ldw", 1),
                CatalogWriteOption("lka", 2),
                CatalogWriteOption("off", 3),
            ),
        )
        val keep = VoiceInvokePlanner.plan("включи удержание полосы", lane, catalog)
        assertEquals(2, (keep as VoiceInvokePlanner.Plan.Immediate).payload.getInt("value"))
        val warn = VoiceInvokePlanner.plan("включи предупреждение полосы", lane, catalog)
        assertEquals(1, (warn as VoiceInvokePlanner.Plan.Immediate).payload.getInt("value"))
        val unnamed = VoiceInvokePlanner.plan("включи полосу", lane, catalog)
        assertTrue(unnamed is VoiceInvokePlanner.Plan.Fail)
        val both = VoiceInvokePlanner.plan("включи удержание и предупреждение", lane, catalog)
        assertTrue(both is VoiceInvokePlanner.Plan.Fail)
    }

    @Test
    fun headlights_lowBeamNotAutoAndUnnamedClarifies() {
        val lights = optionsAction(
            propertyId = 135,
            label = "Режим фар",
            options = listOf(
                CatalogWriteOption("AUTO", 1),
                CatalogWriteOption("PARK", 2),
                CatalogWriteOption("LOW", 3),
                CatalogWriteOption("OFF", 4),
            ),
        )
        val low = VoiceInvokePlanner.plan("включи ближний свет", lights, catalog)
        assertEquals(3, (low as VoiceInvokePlanner.Plan.Immediate).payload.getInt("value"))
        val auto = VoiceInvokePlanner.plan("включи авто", lights, catalog)
        assertEquals(1, (auto as VoiceInvokePlanner.Plan.Immediate).payload.getInt("value"))
        val bare = VoiceInvokePlanner.plan("включи фары", lights, catalog)
        assertTrue(bare is VoiceInvokePlanner.Plan.Fail)
        val high = VoiceInvokePlanner.plan("включи дальний свет", lights, catalog)
        assertTrue(high is VoiceInvokePlanner.Plan.Fail)
    }

    @Test
    fun setVerbWithoutPercent_opensSunroof() {
        // External API sunroof 45: 100% = 11, tilt = 12.
        val sunroof = optionsAction(
            propertyId = 45,
            label = "Люк",
            options = listOf(
                CatalogWriteOption("0%", 1),
                CatalogWriteOption("10%", 2),
                CatalogWriteOption("100%", 11),
                CatalogWriteOption("tilt", 12),
            ),
        ).copy(voiceAliasesRu = listOf("люк", "открой люк", "закрой люк"), signalId = "sunroof")
        for (phrase in listOf(
            "поставь люк",
            "сделай люк",
            "зачем ночная тема, поставь люк",
            "зачем ночная тема, сделай люк",
        )) {
            val plan = VoiceInvokePlanner.plan(phrase, sunroof, catalog)
            assertTrue("«$phrase» $plan", plan is VoiceInvokePlanner.Plan.Immediate)
            assertEquals(11, (plan as VoiceInvokePlanner.Plan.Immediate).payload.getInt("value"))
        }
        val tenth = VoiceInvokePlanner.plan("поставь люк на 10", sunroof, catalog)
        assertEquals(2, (tenth as VoiceInvokePlanner.Plan.Immediate).payload.getInt("value"))
        val tilt = VoiceInvokePlanner.plan("приоткрой люк", sunroof, catalog)
        assertEquals(12, (tilt as VoiceInvokePlanner.Plan.Immediate).payload.getInt("value"))
        val closed = VoiceInvokePlanner.plan("закрой люк", sunroof, catalog)
        assertEquals(1, (closed as VoiceInvokePlanner.Plan.Immediate).payload.getInt("value"))
    }

    @Test
    fun driveMode_twoNamedStatesClarify() {
        val drive = optionsAction(
            propertyId = 70,
            label = "Режим вождения",
            options = listOf(
                CatalogWriteOption("ECO", 2),
                CatalogWriteOption("NOR", 0),
                CatalogWriteOption("SPT", 1),
            ),
        )
        val both = VoiceInvokePlanner.plan("включи спорт и эко режим", drive, catalog)
        assertTrue(both is VoiceInvokePlanner.Plan.Fail)
    }

    private fun optionsAction(
        propertyId: Int,
        label: String,
        options: List<CatalogWriteOption>,
    ): CatalogAction =
        CatalogAction(
            type = "can_command",
            bus = "vehicle",
            propertyId = propertyId,
            label = label,
            safety = "confirm",
            voiceAliasesRu = listOf(label),
            operations = listOf("set"),
            write = CatalogWriteSchema(
                kind = CatalogWriteSchema.KIND_OPTIONS,
                options = options,
            ),
        )
}
