package vad.dashing.voice.nlu

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import vad.dashing.voice.api.CatalogWriteOption
import vad.dashing.voice.api.CatalogWriteSchema

class RelativeAdjustSolverTest {
    private val hvacWrite = CatalogWriteSchema(
        kind = CatalogWriteSchema.KIND_NUMBER,
        options = listOf(
            CatalogWriteOption("21.5", 215),
            CatalogWriteOption("22.0", 220),
            CatalogWriteOption("22.5", 225),
            CatalogWriteOption("23.0", 230),
        ),
        min = 15.5,
        max = 32.5,
        step = 0.5,
        unit = "°C",
    )

    private val volumeWrite = CatalogWriteSchema(
        kind = CatalogWriteSchema.KIND_NUMBER,
        options = emptyList(),
        min = 0.0,
        max = 31.0,
        step = 1.0,
    )

    @Test
    fun warmerPicksNextHalfDegree() {
        val solved = RelativeAdjustSolver.relative(current = 22.0, write = hvacWrite, steps = +1)
        assertNotNull(solved)
        assertEquals("22.5", solved!!.state)
        assertEquals(225, solved.invokeValue)
    }

    @Test
    fun coolerPicksPrevious() {
        val solved = RelativeAdjustSolver.relative(current = 22.5, write = hvacWrite, steps = -1)
        assertNotNull(solved)
        assertEquals("22.0", solved!!.state)
        assertEquals(220, solved.invokeValue)
    }

    @Test
    fun volumeQuieter() {
        val solved = RelativeAdjustSolver.relative(current = 15.0, write = volumeWrite, steps = -1)
        assertNotNull(solved)
        assertEquals(14, solved!!.invokeValue)
    }

    @Test
    fun volumeLouderClampsAtMax() {
        val solved = RelativeAdjustSolver.relative(current = 31.0, write = volumeWrite, steps = +1)
        assertNotNull(solved)
        assertEquals(31, solved!!.invokeValue)
    }

    @Test
    fun absoluteNearestOption() {
        val solved = RelativeAdjustSolver.absolute(22.4, hvacWrite)
        assertNotNull(solved)
        assertEquals("22.5", solved!!.state)
        assertEquals(225, solved.invokeValue)
    }

    @Test
    fun binaryOnOff() {
        val write = CatalogWriteSchema(
            kind = CatalogWriteSchema.KIND_BINARY,
            options = listOf(
                CatalogWriteOption("off", "off"),
                CatalogWriteOption("on", "on"),
            ),
        )
        assertEquals("on", RelativeAdjustSolver.binary(true, write)!!.invokeValue)
        assertEquals("off", RelativeAdjustSolver.binary(false, write)!!.invokeValue)
    }

    @Test
    fun windowPercent_stripsPercentAndMovesByIndex() {
        val windows = CatalogWriteSchema(
            kind = CatalogWriteSchema.KIND_OPTIONS,
            options = listOf(
                CatalogWriteOption("0%", "close"),
                CatalogWriteOption("10%", "vent"),
                CatalogWriteOption("50%", "comfort"),
                CatalogWriteOption("100%", "open"),
            ),
        )
        val open = RelativeAdjustSolver.optionExtreme(active = true, windows)
        assertEquals("100%", open!!.state)
        assertEquals("open", open.invokeValue)
        val close = RelativeAdjustSolver.optionExtreme(active = false, windows)
        assertEquals("0%", close!!.state)
        assertEquals("close", close.invokeValue)
        val absolute = RelativeAdjustSolver.absolute(50.0, windows)
        assertEquals("50%", absolute!!.state)
        val stepped = RelativeAdjustSolver.relativeFromReading("10%", windows, steps = 1)
        assertEquals("50%", stepped!!.state)
    }

    @Test
    fun seatOptions_onOffAndOrdinalStep() {
        val seat = CatalogWriteSchema(
            kind = CatalogWriteSchema.KIND_OPTIONS,
            options = listOf(
                CatalogWriteOption("off", 1),
                CatalogWriteOption("heat_1", 2),
                CatalogWriteOption("heat_2", 3),
                CatalogWriteOption("heat_3", 4),
            ),
        )
        assertEquals(2, RelativeAdjustSolver.optionExtreme(true, seat)!!.invokeValue)
        assertEquals(1, RelativeAdjustSolver.optionExtreme(false, seat)!!.invokeValue)
        val warmer = RelativeAdjustSolver.relativeFromReading("heat_1", seat, steps = 1)
        assertEquals("heat_2", warmer!!.state)
        assertEquals(3, warmer.invokeValue)
    }

    @Test
    fun seatHeatAndVent_relativeStaysInsideGroup() {
        val seat = CatalogWriteSchema(
            kind = CatalogWriteSchema.KIND_OPTIONS,
            options = listOf(
                CatalogWriteOption("off", 1),
                CatalogWriteOption("vent_1", 5),
                CatalogWriteOption("vent_2", 6),
                CatalogWriteOption("vent_3", 7),
                CatalogWriteOption("heat_1", 2),
                CatalogWriteOption("heat_2", 3),
                CatalogWriteOption("heat_3", 4),
            ),
        )
        val hotter = RelativeAdjustSolver.relativeFromReading("heat_3", seat, steps = 1)
        assertEquals("heat_3", hotter!!.state)
        assertEquals(4, hotter.invokeValue)
        val cooler = RelativeAdjustSolver.relativeFromReading("heat_1", seat, steps = -1)
        assertEquals("heat_1", cooler!!.state)
        val ventUp = RelativeAdjustSolver.relativeFromReading("vent_1", seat, steps = 1)
        assertEquals("vent_2", ventUp!!.state)
        assertEquals(6, ventUp.invokeValue)
        val fromOff = RelativeAdjustSolver.relativeFromReading("off", seat, steps = 1)
        assertEquals("heat_1", fromOff!!.state)
        assertEquals(2, fromOff.invokeValue)
    }

    @Test
    fun optionByToken_sportFaceHeatAndLegs() {
        val drive = CatalogWriteSchema(
            kind = CatalogWriteSchema.KIND_OPTIONS,
            options = listOf(
                CatalogWriteOption("ECO", 2),
                CatalogWriteOption("SPT", 1),
            ),
        )
        assertEquals(1, RelativeAdjustSolver.optionByToken("sport", drive)!!.invokeValue)
        assertEquals("SPT", RelativeAdjustSolver.optionByToken("sport", drive)!!.state)
        val namedSport = CatalogWriteSchema(
            kind = CatalogWriteSchema.KIND_OPTIONS,
            options = listOf(CatalogWriteOption("sport", 7)),
        )
        assertEquals(7, RelativeAdjustSolver.optionByToken("sport", namedSport)!!.invokeValue)
        val blow = CatalogWriteSchema(
            kind = CatalogWriteSchema.KIND_OPTIONS,
            options = listOf(
                CatalogWriteOption("foot", 2),
                CatalogWriteOption("face", 1),
                CatalogWriteOption("face_foot", 3),
            ),
        )
        assertEquals(1, RelativeAdjustSolver.optionByToken("face", blow)!!.invokeValue)
        assertEquals(2, RelativeAdjustSolver.optionByToken("legs", blow)!!.invokeValue)
        val seat = CatalogWriteSchema(
            kind = CatalogWriteSchema.KIND_OPTIONS,
            options = listOf(
                CatalogWriteOption("off", 1),
                CatalogWriteOption("heat_1", 2),
                CatalogWriteOption("vent_1", 5),
            ),
        )
        assertEquals(2, RelativeAdjustSolver.optionByToken("heat_1", seat)!!.invokeValue)
    }

    @Test
    fun laneAndHeadlights_namedStateBeatsFirstOption() {
        val lane = named("ldw" to 1, "lka" to 2, "off" to 3)
        assertEquals("lka", RelativeAdjustSolver.matchPhrase("включи удержание полосы", lane)!!.state)
        assertEquals("ldw", RelativeAdjustSolver.matchPhrase("включи предупреждение полосы", lane)!!.state)
        assertEquals("ldw", RelativeAdjustSolver.matchPhrase("включи ldw", lane)!!.state)
        assertEquals("lka", RelativeAdjustSolver.matchPhrase("включи lka", lane)!!.state)
        assertNull(RelativeAdjustSolver.matchPhrase("включи полосу", lane))
        assertNull(RelativeAdjustSolver.matchPhrase("включи удержание и предупреждение", lane))

        val lights = named("AUTO" to 1, "PARK" to 2, "LOW" to 3, "OFF" to 4)
        assertEquals("LOW", RelativeAdjustSolver.matchPhrase("включи ближний свет", lights)!!.state)
        assertEquals("AUTO", RelativeAdjustSolver.matchPhrase("включи авто", lights)!!.state)
        assertEquals("PARK", RelativeAdjustSolver.matchPhrase("включи габариты", lights)!!.state)
        assertNull(RelativeAdjustSolver.matchPhrase("включи фары", lights))
        assertNull(RelativeAdjustSolver.matchPhrase("включи дальний свет", lights))
        assertNull(RelativeAdjustSolver.optionExtreme(true, lights, allowUnnamed = false))
        assertEquals("AUTO", RelativeAdjustSolver.optionExtreme(true, lights)!!.state)

        val drive = named("ECO" to 2, "NOR" to 0, "SPT" to 1)
        assertNull(RelativeAdjustSolver.matchPhrase("включи спорт и эко", drive))
        assertEquals("SPT", RelativeAdjustSolver.matchPhrase("включи спорт режим", drive)!!.state)
        assertEquals("ECO", RelativeAdjustSolver.matchPhrase("включи эко режим", drive)!!.state)
    }

    @Test
    fun synonymLegCues_keepCatalogOrder() {
        val blow = named("foot" to 2, "legs" to 8)
        assertEquals("foot", RelativeAdjustSolver.matchPhrase("в ноги", blow)!!.state)
    }

    private fun named(vararg states: Pair<String, Int>): CatalogWriteSchema =
        CatalogWriteSchema(
            kind = CatalogWriteSchema.KIND_OPTIONS,
            options = states.map { (state, value) -> CatalogWriteOption(state, value) },
        )
}
