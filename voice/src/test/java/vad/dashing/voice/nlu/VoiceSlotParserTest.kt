package vad.dashing.voice.nlu

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceSlotParserTest {
    @Test
    fun relativeWarmerAndCooler() {
        assertEquals(VoiceSlotParser.Slot.Relative(+1), VoiceSlotParser.parse("сделай потеплее"))
        assertEquals(VoiceSlotParser.Slot.Relative(-1), VoiceSlotParser.parse("похолоднее"))
    }

    @Test
    fun relativeVolume() {
        assertEquals(VoiceSlotParser.Slot.Relative(+1), VoiceSlotParser.parse("громче"))
        assertEquals(VoiceSlotParser.Slot.Relative(-1), VoiceSlotParser.parse("сделай тише"))
    }

    @Test
    fun binaryOnOff() {
        assertEquals(VoiceSlotParser.Slot.Binary(true), VoiceSlotParser.parse("включи климат"))
        assertEquals(VoiceSlotParser.Slot.Binary(false), VoiceSlotParser.parse("выключи климат"))
        assertEquals(VoiceSlotParser.Slot.Binary(true), VoiceSlotParser.parse("включить обогрев"))
        assertEquals(VoiceSlotParser.Slot.Binary(false), VoiceSlotParser.parse("выключить обогрев"))
    }

    @Test
    fun binaryCue_ignoresFutureTense() {
        assertEquals(VoiceSlotParser.Slot.None, VoiceSlotParser.parse("когда включится обогрев"))
        assertEquals(VoiceSlotParser.Slot.None, VoiceSlotParser.parse("когда выключится обогрев"))
    }

    @Test
    fun pulseOpenClose() {
        assertEquals(VoiceSlotParser.Slot.Pulse(true), VoiceSlotParser.parse("открой багажник"))
        assertEquals(VoiceSlotParser.Slot.Pulse(false), VoiceSlotParser.parse("закрой багажник"))
        assertEquals(VoiceSlotParser.Slot.Pulse(true), VoiceSlotParser.parse("откройте люк"))
        assertEquals(VoiceSlotParser.Slot.Pulse(false), VoiceSlotParser.parse("закройте люк"))
        assertEquals(VoiceSlotParser.Slot.Pulse(true), VoiceSlotParser.parse("подними багажник"))
        assertEquals(VoiceSlotParser.Slot.Pulse(false), VoiceSlotParser.parse("опусти багажник"))
    }

    @Test
    fun absoluteNumber() {
        val slot = VoiceSlotParser.parse("температура 22.5")
        assertTrue(slot is VoiceSlotParser.Slot.AbsoluteNumber)
        assertEquals(22.5, (slot as VoiceSlotParser.Slot.AbsoluteNumber).value, 1e-6)
    }

    @Test
    fun absoluteVolumeInt() {
        val slot = VoiceSlotParser.parse("громкость 15")
        assertTrue(slot is VoiceSlotParser.Slot.AbsoluteNumber)
        assertEquals(15.0, (slot as VoiceSlotParser.Slot.AbsoluteNumber).value, 1e-6)
    }

    @Test
    fun relativeBrightness() {
        assertEquals(VoiceSlotParser.Slot.Relative(+1), VoiceSlotParser.parse("ярче"))
        assertEquals(VoiceSlotParser.Slot.Relative(-1), VoiceSlotParser.parse("темнее"))
    }

    @Test
    fun relativeCruise() {
        assertEquals(VoiceSlotParser.Slot.Relative(+1), VoiceSlotParser.parse("круиз плюс"))
        assertEquals(VoiceSlotParser.Slot.Relative(-1), VoiceSlotParser.parse("круиз минус"))
    }

    @Test
    fun repeatCue() {
        assertEquals(VoiceSlotParser.Slot.RepeatLast, VoiceSlotParser.parse("ещё"))
        assertEquals(VoiceSlotParser.Slot.RepeatLast, VoiceSlotParser.parse("еще раз"))
        assertEquals(VoiceSlotParser.Slot.Relative(+1), VoiceSlotParser.parse("ещё потеплее"))
    }

    @Test
    fun spelledNumbers_volumeAndCruise() {
        assertEquals(VoiceSlotParser.Slot.AbsoluteNumber(22.0), VoiceSlotParser.parse("громкость двадцать два"))
        assertEquals(VoiceSlotParser.Slot.AbsoluteNumber(150.0), VoiceSlotParser.parse("круиз сто пятьдесят"))
        assertEquals(VoiceSlotParser.Slot.AbsoluteNumber(35.0), VoiceSlotParser.parse("температура тридцать пять"))
        assertEquals(VoiceSlotParser.Slot.AbsoluteNumber(0.0), VoiceSlotParser.parse("громкость ноль"))
        assertEquals(VoiceSlotParser.Slot.AbsoluteNumber(11.0), VoiceSlotParser.parse("одиннадцать"))
        assertEquals(VoiceSlotParser.Slot.AbsoluteNumber(21.0), VoiceSlotParser.parse("двадцать одна"))
        assertEquals(VoiceSlotParser.Slot.AbsoluteNumber(5.0), VoiceSlotParser.parse("пять"))
        assertEquals(VoiceSlotParser.Slot.Relative(+1), VoiceSlotParser.parse("сделай потеплее"))
    }

    @Test
    fun extractAbsoluteNumber_keepsNumberNextToBinaryCue() {
        assertEquals(3.0, VoiceSlotParser.extractAbsoluteNumber("включи обдув на три")!!, 0.0)
        assertEquals(3.0, VoiceSlotParser.extractAbsoluteNumber("включи обдув на 3")!!, 0.0)
        assertEquals(null, VoiceSlotParser.extractAbsoluteNumber("выключи обдув"))
    }

    @Test
    fun combineClarify_keepsOriginalAndReply() {
        assertEquals(
            "температура двадцать два слева",
            VoiceSlotParser.combineClarify("температура двадцать два", "слева"),
        )
        assertEquals(
            VoiceSlotParser.Slot.AbsoluteNumber(23.0),
            VoiceSlotParser.parse(VoiceSlotParser.combineClarify("температура двадцать два", "двадцать три")),
        )
    }
}
