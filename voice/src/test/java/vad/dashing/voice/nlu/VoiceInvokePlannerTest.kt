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
    }
}
