package vad.dashing.tbox.obd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import vad.dashing.tbox.valueToString

class Elm327ProtocolTest {
    @Test
    fun parseIsoTp_singleFrame_ats0() {
        val payload = Elm327Protocol.parseIsoTpMultiframe("0: 62 DE AD 01 02 03")!!
        assertEquals(listOf(0x62, 0xDE, 0xAD, 0x01, 0x02, 0x03), payload)
    }

    @Test
    fun parseIsoTp_multiframe_ats0_linesWithLengthMarker() {
        // Real ELM327 v1.4 + ATS0 shape (historical live `22 DE AD` Error Record):
        // `026` marker (38 UDS bytes after PCI accounting), indexed 7-byte lines.
        val raw = "026\r\n" +
            "0: 62 DE AD 00 00 00 00\r\n" +
            "1: 00 00 00 00 00 11 22\r\n" +
            "2: 33 44 55 66 77 88 99\r\n" +
            "3: AA BB CC DD EE FF 01\r\n" +
            "4: 02 03 04 05 06 07 08\r\n" +
            "5: 09 0A 0B 0C 0D 0E\r\n" +
            ">"
        val payload = Elm327Protocol.parseIsoTpMultiframe(raw)!!
        assertEquals(0x62, payload[0])
        assertEquals(0xDE, payload[1])
        assertEquals(0xAD, payload[2])
        assertEquals(41, payload.size) // 3 header + 38 data bytes
    }

    @Test
    fun parseIsoTp_multiframe_softwareConfiguration_d009() {
        // SoftwareConfiguration DID D0 09: ISO-TP length 0x23 (35) = 62 D0 09 + 32.
        val raw = "023\r\n" +
            "0: 62 D0 09 00 00 00 00\r\n" +
            "1: 00 00 00 A2 00 00 00\r\n" +
            "2: 00 00 03 00 00 00 00\r\n" +
            "3: 00 00 00 00 00 00 00\r\n" +
            "4: 00 00 00 00 00 FF DF\r\n" +
            ">"
        val payload = Elm327Protocol.parseIsoTpMultiframe(raw)!!
        assertEquals(0x62, payload[0])
        assertEquals(0xD0, payload[1])
        assertEquals(0x09, payload[2])
        assertEquals(35, payload.size) // 3 header + 32 config bytes
    }

    @Test
    fun parseIsoTp_multiframe_ath1_canIdForm() {
        // ATH1 shape: CAN ID + PCI + data (FF carries the total-length byte after PCI).
        val raw = "7EA 10 26 62 DE AD 00 00 00\r\n" +
            "7EA 21 00 00 00 00 00 11 22\r\n" +
            "7EA 22 33 44 55 66 77 88 99\r\n" +
            "7EA 23 AA BB CC DD EE FF 01\r\n" +
            "7EA 24 02 03 04 05 06 07 08\r\n" +
            "7EA 25 09 0A 0B 00 00 00 00\r\n" +
            ">"
        val payload = Elm327Protocol.parseIsoTpMultiframe(raw)!!
        assertEquals(0x62, payload[0])
        assertEquals(41, payload.size) // 3 header + 38 data bytes
    }

    @Test
    fun parseIsoTp_singleFrameInline_ats0() {
        val payload = Elm327Protocol.parseIsoTpMultiframe("62 DE AD 55")!!
        assertEquals(listOf(0x62, 0xDE, 0xAD, 0x55), payload)
    }

    @Test
    fun parseIsoTp_singleFrameCompact_ats0_noSpaces() {
        // Init leaves ATS0: short Jetour RDBI replies arrive as one hex blob.
        val payload = Elm327Protocol.parseIsoTpMultiframe("62010A0B1C")!!
        assertEquals(listOf(0x62, 0x01, 0x0A, 0x0B, 0x1C), payload)
    }

    @Test
    fun parseIsoTp_singleFrameCompact_withIsoTpPci() {
        // ATH0 clone that still prints SF PCI (`05` = 5 UDS bytes; trailing pad ignored).
        val payload = Elm327Protocol.parseIsoTpMultiframe("0562010A0B1CAA")!!
        assertEquals(listOf(0x62, 0x01, 0x0A, 0x0B, 0x1C), payload)
    }

    @Test
    fun parseIsoTp_singleFrameSpaced_withIsoTpPci() {
        val payload = Elm327Protocol.parseIsoTpMultiframe("05 62 01 0A 0B 1C AA")!!
        assertEquals(listOf(0x62, 0x01, 0x0A, 0x0B, 0x1C), payload)
    }

    @Test
    fun parseIsoTp_multiframe_ats0_nospaceIndexedLines() {
        // Live clone shape: indexed lines with no spaces after the index
        // (`0:62DEAD…`) and no spaces between payload bytes.
        val raw = "026\r\n" +
            "0:62DEAD0000000000\r\n" +
            "1:0000000000112233\r\n" +
            "2:445566778899AABB\r\n" +
            "3:CCDDEEFF01020304\r\n" +
            "4:05060708090A0B0C\r\n" +
            "5:0D\r\n" +
            ">"
        val payload = Elm327Protocol.parseIsoTpMultiframe(raw)!!
        assertEquals(0x62, payload[0])
        assertEquals(0xDE, payload[1])
        assertEquals(0xAD, payload[2])
        assertEquals(41, payload.size) // 3 header + 38 data bytes
    }

    @Test
    fun parseIsoTp_gluedLengthMarkerAndIndexedFirstFrame() {
        // Live clone dump (D0 09): length marker and first indexed line on one
        // physical line. Without peeling the marker the ATH1 branch drops it.
        val payload = Elm327Protocol.parseIsoTpMultiframe("023 0:62D009FFFFFFF")!!
        assertEquals(listOf(0x62, 0xD0, 0x09, 0xFF, 0xFF, 0xFF), payload)
    }

    @Test
    fun parseIsoTp_gluedLengthMarker_fullMultiframeNospace() {
        val raw = "023 0:62D00900000000\r\n" +
            "1:000000A2000000\r\n" +
            "2:00000300000000\r\n" +
            "3:00000000000000\r\n" +
            "4:0000000000FFDF\r\n" +
            ">"
        val payload = Elm327Protocol.parseIsoTpMultiframe(raw)!!
        assertEquals(0x62, payload[0])
        assertEquals(0xD0, payload[1])
        assertEquals(0x09, payload[2])
        assertEquals(35, payload.size)
    }

    @Test
    fun parseIsoTp_negativeResponseNospaceIndexedIsNull() {
        assertNull(Elm327Protocol.parseIsoTpMultiframe("0:7F2231"))
    }

    @Test
    fun formatUdsNegativeResponseCode_compactAndSpaced() {
        assertEquals("7F2222", Elm327Protocol.formatUdsNegativeResponseCode("7F2222"))
        assertEquals("7F2222", Elm327Protocol.formatUdsNegativeResponseCode("7F 22 22"))
        assertEquals("7F2231", Elm327Protocol.formatUdsNegativeResponseCode("0:7F2231"))
        assertEquals("7F2231", Elm327Protocol.formatUdsNegativeResponseCode("037F2231"))
        assertNull(Elm327Protocol.formatUdsNegativeResponseCode("023 0:62D009FFFFFFF"))
    }

    @Test
    fun parseIsoTp_negativeResponseCompactAndPciIsNull() {
        // ATS0 compact NRC, and the same reply with leftover SF PCI (`03` = 3 bytes).
        assertNull(Elm327Protocol.parseIsoTpMultiframe("7F2231"))
        assertNull(Elm327Protocol.parseIsoTpMultiframe("037F2231"))
    }

    @Test
    fun parseIsoTp_oddLengthCompactHexIsNull() {
        // Truncated ATS0 blob: dropping the last nibble used to yield a short payload.
        assertNull(Elm327Protocol.parseIsoTpMultiframe("62010A0B1"))
        assertNull(Elm327Protocol.parseIsoTpMultiframe("037F223"))
    }

    @Test
    fun assembleObdPayloadBytes_oddLengthHexIsRejected() {
        assertTrue(Elm327Protocol.assembleObdPayloadBytes("62010A0B1").isEmpty())
        assertEquals(
            listOf(0x62, 0x01, 0x0A, 0x0B, 0x1C),
            Elm327Protocol.assembleObdPayloadBytes("62010A0B1C"),
        )
    }

    @Test
    fun parseIsoTp_negativeResponseIsNull() {
        // `7F 22 31` is a UDS negative response, not ISO-TP framing.
        assertNull(Elm327Protocol.parseIsoTpMultiframe("0: 7F 22 31"))
    }

    @Test
    fun parseIsoTp_noDataIsNull() {
        assertNull(Elm327Protocol.parseIsoTpMultiframe("NO DATA"))
    }

    @Test
    fun decodeMode01_rpm() {
        val data = byteArrayOf(0x1A.toByte(), 0xF8.toByte()) // 6904/4 = 1726
        assertEquals(1726.0, Elm327Protocol.decodeMode01Pid(0x0C, data)!!, 0.01)
    }

    @Test
    fun decodeMode01_speed() {
        assertEquals(80.0, Elm327Protocol.decodeMode01Pid(0x0D, byteArrayOf(80))!!, 0.01)
    }

    @Test
    fun decodeMode01_coolant() {
        assertEquals(50.0, Elm327Protocol.decodeMode01Pid(0x05, byteArrayOf(90))!!, 0.01)
    }

    @Test
    fun parseMode01DataBytes_withSpacesAndPromptNoise() {
        val raw = "SEARCHING...\r41 0C 1A F8\r>"
        val data = Elm327Protocol.parseMode01DataBytes(raw, 0x0C)!!
        assertEquals(2, data.size)
        assertEquals(0x1A, data[0].toInt() and 0xFF)
        assertEquals(0xF8, data[1].toInt() and 0xFF)
    }

    @Test
    fun looksLikeElm327_caseInsensitive() {
        assertTrue(Elm327Protocol.looksLikeElm327("\rELM327 v1.5\r>"))
        assertTrue(Elm327Protocol.looksLikeElm327("elm327 v2.1"))
        assertTrue(!Elm327Protocol.looksLikeElm327("OK"))
        assertTrue(!Elm327Protocol.looksLikeElm327(""))
    }

    @Test
    fun parseAdapterVoltage() {
        assertEquals(12.6, Elm327Protocol.parseAdapterVoltage("12.6V")!!, 0.01)
        assertEquals(13.1, Elm327Protocol.parseAdapterVoltage("13.1")!!, 0.01)
    }

    @Test
    fun parseStoredDtcs_single() {
        // 43 01 03 01 => one DTC P0301
        val result = Elm327Protocol.parseStoredDtcs("43 01 03 01")
        assertTrue(result.isSuccess)
        val codes = result.getOrThrow()
        assertEquals(1, codes.size)
        assertEquals("P0301", codes[0].code)
    }

    @Test
    fun parseStoredDtcs_noData() {
        val result = Elm327Protocol.parseStoredDtcs("NO DATA")
        assertTrue(result.isSuccess)
        assertTrue(result.getOrThrow().isEmpty())
    }

    @Test
    fun parseStoredDtcs_unableToConnect_isFailure() {
        val result = Elm327Protocol.parseStoredDtcs("UNABLE TO CONNECT")
        assertTrue(result.isFailure)
    }

    @Test
    fun parsePidSupportBitfield_0100_example() {
        // Classic example: BE 1F B8 13 → PIDs incl. 0x0C, 0x0D; next page via 0x20 bit
        // A=0xBE: 10111110 → 01,03,04,05,06,07
        // Better use a hand-built mask: A7..D0 for PIDs 01..20
        // Set only 0x0C (offset 11 → byte1 bit4) and 0x20 next flag (D0)
        // PID 0x0C: offset = 0x0C - 1 = 11 → byteIndex=1, bit from MSB: bit position in byte = 7-(11%8)=7-3=4 → B bit4
        // So B = 0x10
        // next 0x20: offset 31 → byte3 bit0 → D = 0x01
        val raw = "41 00 00 10 00 01"
        val page = Elm327Protocol.parsePidSupportBitfield(raw, 0x00).getOrThrow()
        assertTrue(0x0C in page.supportedPids)
        assertEquals(0x20, page.nextBitfieldPid)
    }

    @Test
    fun parsePidSupportBitfield_twoEcus_areOrTogether() {
        val raw = "41 00 BE 1F A8 13\r41 00 80 00 00 01\r>"
        val page = Elm327Protocol.parsePidSupportBitfield(raw, 0x00).getOrThrow()
        assertTrue(0x0C in page.supportedPids)
        assertTrue(0x01 in page.supportedPids)
        assertEquals(0x20, page.nextBitfieldPid)
        val onlySecond = Elm327Protocol.parsePidSupportBitfield(
            "41 00 00 00 00 00\r41 00 01 00 00 00\r>",
            0x00,
        ).getOrThrow()
        assertEquals(setOf(0x08), onlySecond.supportedPids)
    }

    @Test
    fun parseMode02PidSupportBitfield_twoEcus_areOrTogether() {
        val raw = "42 00 00 BE 1F A8 13\r42 00 00 01 00 00 00\r>"
        val page = Elm327Protocol.parseMode02PidSupportBitfield(raw, 0x00).getOrThrow()
        assertTrue(0x0C in page.supportedPids)
        assertTrue(0x08 in page.supportedPids)
    }

    @Test
    fun parsePidSupportBitfield_noNextPage() {
        // Only PID 0x05: offset 4 → byte0 bit3 → A = 0x08
        val raw = "41 00 08 00 00 00"
        val page = Elm327Protocol.parsePidSupportBitfield(raw, 0x00).getOrThrow()
        assertEquals(setOf(0x05), page.supportedPids)
        assertEquals(null, page.nextBitfieldPid)
    }

    @Test
    fun parsePendingDtcs_single() {
        val result = Elm327Protocol.parsePendingDtcs("47 01 03 01")
        assertTrue(result.isSuccess)
        assertEquals("P0301", result.getOrThrow().single().code)
    }

    @Test
    fun parseClearDtcs_ok() {
        assertTrue(Elm327Protocol.parseClearDtcsResponse("44").isSuccess)
        assertTrue(Elm327Protocol.parseClearDtcsResponse("OK").isSuccess)
        assertTrue(Elm327Protocol.parseClearDtcsResponse("NO DATA").isFailure)
        assertTrue(Elm327Protocol.parseClearDtcsResponse("SEARCHING...").isFailure)
    }

    @Test
    fun isSilentTimeout_detection() {
        // Blank response at any elapsed time — adapter never answered.
        assertTrue(Elm327Protocol.isSilentTimeout("", 100L, 4_000L))
        assertTrue(Elm327Protocol.isSilentTimeout("   \r\n", 3_990L, 4_000L))
        // Full window elapsed without a prompt — partial data, dead-ish link.
        assertTrue(Elm327Protocol.isSilentTimeout("41 0C 1A", 4_000L, 4_000L))
        assertTrue(Elm327Protocol.isSilentTimeout("41 0C 1A", 4_015L, 4_000L))
        // Prompt received inside the window — healthy, even for slow VIN requests.
        assertTrue(!Elm327Protocol.isSilentTimeout("49 02 01", 9_500L, 10_000L))
        assertTrue(!Elm327Protocol.isSilentTimeout("12.6V", 20L, 4_000L))
    }

    @Test
    fun restoreObdAdapterCommands_returnsInitTimeout() {
        assertEquals("ATST32", Elm327Protocol.INIT_TIMEOUT_COMMAND)
        assertEquals("ATST64", Elm327Protocol.JETOUR_UDS_TIMEOUT_COMMAND)
        assertEquals(
            listOf("ATAR", "ATFC SM 0", "ATSH 7DF", "ATSP0", "ATST32"),
            Elm327Protocol.RESTORE_OBD_ADAPTER_COMMANDS,
        )
        assertTrue(Elm327Protocol.INIT_COMMANDS.none { it.startsWith("ATST") })
    }

    @Test
    fun jetourUdsAdapterSetupOk_requiresCheckedAtst64Reply() {
        assertTrue(Elm327Protocol.jetourUdsAdapterSetupOk("OK", "OK"))
        assertTrue(Elm327Protocol.isAtCommandOk("OK\r>"))
        assertTrue(!Elm327Protocol.jetourUdsAdapterSetupOk("?", "OK"))
        assertTrue(!Elm327Protocol.jetourUdsAdapterSetupOk("OK", "?"))
        assertTrue(!Elm327Protocol.jetourUdsAdapterSetupOk("OK", ""))
        assertTrue(!Elm327Protocol.jetourUdsAdapterSetupOk("OK", ">"))
        assertTrue(!Elm327Protocol.jetourUdsAdapterSetupOk("OK", "ERROR"))
        assertTrue(!Elm327Protocol.isAtCommandOk(""))
        assertTrue(!Elm327Protocol.isElmError(""))
    }

    @Test
    fun isElmError_busInitOk_isNotError() {
        assertTrue(!Elm327Protocol.isElmError("BUS INIT: OK"))
        assertTrue(!Elm327Protocol.isElmError("SEARCHING...\rBUS INIT: OK\r41 0C 1A F8"))
        assertTrue(Elm327Protocol.isElmError("BUS INIT: ERROR"))
        assertTrue(Elm327Protocol.isElmError("UNABLE TO CONNECT"))
        assertTrue(Elm327Protocol.isElmError("?"))
    }

    @Test
    fun parsePermanentDtcs_single() {
        val result = Elm327Protocol.parsePermanentDtcs("4A 01 03 01")
        assertTrue(result.isSuccess)
        assertEquals("P0301", result.getOrThrow().single().code)
    }

    @Test
    fun parseVin_multiline() {
        // Classic multi-frame VIN for WVWZZZ1JZ3W386752
        val raw = """
            49 02 01 00 57 56 57
            49 02 02 5A 5A 5A 31
            49 02 03 4A 5A 33 57
            49 02 04 33 38 36 37
            49 02 05 35 32
        """.trimIndent()
        val vin = Elm327Protocol.parseVin(raw).getOrThrow()
        assertEquals("WVWZZZ1JZ3W386752", vin)
    }

    @Test
    fun parseVin_noData() {
        assertNull(Elm327Protocol.parseVin("NO DATA").getOrThrow())
    }

    @Test
    fun decodeMode01_fuelRate_andTrim() {
        assertEquals(12.5, Elm327Protocol.decodeMode01Pid(0x5E, byteArrayOf(0x00, 0xFA.toByte()))!!, 0.01)
        assertEquals(0.0, Elm327Protocol.decodeMode01Pid(0x06, byteArrayOf(0x80.toByte()))!!, 0.01)
    }

    @Test
    fun decodeMode01_catalyst_and_eqRatio() {
        // ((0x0F*256)+0xA0)/10 - 40 = 4000/10 - 40 = 360
        assertEquals(
            360.0,
            Elm327Protocol.decodeMode01Pid(0x3C, byteArrayOf(0x0F, 0xA0.toByte()))!!,
            0.01,
        )
        // 32768/32768 = 1.0
        assertEquals(
            1.0,
            Elm327Protocol.decodeMode01Pid(0x44, byteArrayOf(0x80.toByte(), 0x00))!!,
            0.001,
        )
    }

    @Test
    fun parseAtTextResponse_stripsNoise() {
        assertEquals("ISO 15765-4 (CAN 11/500)", Elm327Protocol.parseAtTextResponse("ISO 15765-4 (CAN 11/500)"))
    }

    @Test
    fun mode02Request_format() {
        assertEquals("020C00", Elm327Protocol.mode02Request(0x0C))
        assertEquals("020200", Elm327Protocol.mode02Request(Elm327Protocol.FREEZE_FRAME_DTC_PID))
        assertEquals("020C", Elm327Protocol.mode02LegacyRequest(0x0C))
    }

    @Test
    fun isDangerousTerminalCommand_serviceBytes() {
        for (cmd in listOf("04", "14", "27 01", "27 03", "2E D0 09", "31 01", "11 01", "28 00", "85 02")) {
            assertTrue(cmd, Elm327Protocol.isDangerousTerminalCommand(cmd))
        }
        for (cmd in listOf("ATZ", "ATSH 74A", "atdp", "010C", "22 D0 09", "22 DE AD", "10 03", "", "   ")) {
            assertTrue(cmd, !Elm327Protocol.isDangerousTerminalCommand(cmd))
        }
    }

    @Test
    fun mode02ShouldRetryLegacy_noDataOrNegative() {
        assertTrue(Elm327Protocol.mode02ShouldRetryLegacy("NO DATA"))
        assertTrue(Elm327Protocol.mode02ShouldRetryLegacy("7F0213"))
        assertTrue(Elm327Protocol.mode02ShouldRetryLegacy("7F 02 22"))
        assertTrue(!Elm327Protocol.mode02ShouldRetryLegacy("42 0C 00 1A F8"))
        assertTrue(!Elm327Protocol.mode02ShouldRetryLegacy("SEARCHING...\r42 0C 00 1A F8\r>"))
    }

    @Test
    fun parseMode02DataBytes_stripsFrameNumber() {
        // 42 0C 00 1A F8 → RPM data after frame 00
        val data = Elm327Protocol.parseMode02DataBytes("42 0C 00 1A F8", 0x0C)!!
        assertEquals(2, data.size)
        assertEquals(0x1A, data[0].toInt() and 0xFF)
        assertEquals(0xF8, data[1].toInt() and 0xFF)
        assertEquals(1726.0, Elm327Protocol.decodeMode01Pid(0x0C, data)!!, 0.01)
    }

    @Test
    fun parseFreezeFrameDtc_p0301() {
        val result = Elm327Protocol.parseFreezeFrameDtc("42 02 00 03 01")
        assertTrue(result.isSuccess)
        assertEquals("P0301", result.getOrThrow()!!.code)
    }

    @Test
    fun parseFreezeFrameDtc_noData() {
        val result = Elm327Protocol.parseFreezeFrameDtc("NO DATA")
        assertTrue(result.isSuccess)
        assertNull(result.getOrThrow())
    }

    @Test
    fun parseMode02PidSupportBitfield_mirrorsMode01Layout() {
        // Same mask as Mode 01 test: PID 0x0C + next page 0x20
        val raw = "42 00 00 00 10 00 01"
        val page = Elm327Protocol.parseMode02PidSupportBitfield(raw, 0x00).getOrThrow()
        assertTrue(0x0C in page.supportedPids)
        assertEquals(0x20, page.nextBitfieldPid)
    }

    @Test
    fun parseMonitorStatus_spark_milOn_withIncompleteCatalyst() {
        // A: MIL + 1 DTC = 0x81
        // B: spark, misfire+fuel+components available, all complete = 0x07
        // C: catalyst available only = 0x01
        // D: catalyst incomplete = 0x01
        val raw = "41 01 81 07 01 01"
        val status = Elm327Protocol.parseMonitorStatus(raw, 0x01).getOrThrow()
        assertTrue(status.milOn)
        assertEquals(1, status.confirmedDtcCount)
        assertTrue(status.sparkIgnition)
        val catalyst = status.monitors.first { it.id == ObdMonitorStatus.SPARK_CATALYST }
        assertTrue(catalyst.available)
        assertTrue(catalyst.incomplete)
        val misfire = status.monitors.first { it.id == ObdMonitorStatus.SPARK_MISFIRE }
        assertTrue(misfire.available)
        assertTrue(misfire.complete)
    }

    @Test
    fun parseVin_canMultiframe_nospaceIndexed() {
        val raw = "014\r0:490201314731\r1:4A433534343452\r2:37323532333637\r\r>"
        assertEquals("1G1JC5444R7252367", Elm327Protocol.parseVin(raw).getOrThrow())
    }

    @Test
    fun parseVin_canMultiframe_spacedIndexed() {
        val raw = "014\r0: 49 02 01 31 47 31\r1: 4A 43 35 34 34 34 52\r2: 37 32 35 32 33 36 37\r\r>"
        assertEquals("1G1JC5444R7252367", Elm327Protocol.parseVin(raw).getOrThrow())
    }

    @Test
    fun parseStoredDtcs_canMultiframe_fourCodes() {
        val raw = "00A\r0:43040133030001\r1:71042000000000\r\r>"
        val codes = Elm327Protocol.parseStoredDtcs(raw).getOrThrow().map { it.code }
        assertEquals(listOf("P0133", "P0300", "P0171", "P0420"), codes)
    }

    @Test
    fun parseStoredDtcs_canSingleFrame_twoCodes() {
        val codes = Elm327Protocol.parseStoredDtcs("430201330300").getOrThrow().map { it.code }
        assertEquals(listOf("P0133", "P0300"), codes)
    }

    @Test
    fun parseStoredDtcs_headerByteInsideDtc_isKept() {
        // C0300 is 43 00 inside a Mode 03 (0x43) reply. Must not end the frame early.
        val codes = Elm327Protocol.parseStoredDtcs("4302430001330000").getOrThrow().map { it.code }
        assertEquals(listOf("C0300", "P0133"), codes)
    }

    @Test
    fun parseStoredDtcs_separateEcuLines() {
        val raw = "43 01 03 01\r43 01 04 20\r>"
        val codes = Elm327Protocol.parseStoredDtcs(raw).getOrThrow().map { it.code }
        assertEquals(listOf("P0301", "P0420"), codes)
    }

    @Test
    fun parseStoredDtcs_legacySixDataBytes_withoutCount() {
        val codes = Elm327Protocol.parseStoredDtcs("43 01 33 03 00 01 71").getOrThrow().map { it.code }
        assertEquals(listOf("P0133", "P0300", "P0171"), codes)
    }

    @Test
    fun parseMode01_busInitDotsOk_doesNotShiftBytes() {
        val raw = "BUS INIT: ...OK\r410C1AF8\r>"
        val data = Elm327Protocol.parseMode01DataBytes(raw, 0x0C)!!
        assertEquals(0x1A, data[0].toInt() and 0xFF)
        assertEquals(0xF8, data[1].toInt() and 0xFF)
        assertTrue(!Elm327Protocol.isElmError(raw))
        assertTrue(!Elm327Protocol.isElmError("BUS INIT: ...OK"))
    }

    @Test
    fun assembleObdPayload_ignoresStatusWords() {
        assertTrue(Elm327Protocol.assembleObdPayloadBytes("NO DATA").isEmpty())
        assertTrue(Elm327Protocol.assembleObdPayloadBytes("SEARCHING...").isEmpty())
        assertTrue(Elm327Protocol.assembleObdPayloadBytes("BUS INIT: ...OK").isEmpty())
        assertTrue(Elm327Protocol.assembleObdPayloadBytes("BUS INIT: OK").isEmpty())
    }

    @Test
    fun parseStoredDtcs_ath1MultiFrame() {
        val raw = "7E8 10 0A 43 04 01 33 03 00\r7E8 21 01 71 04 20 00 00 00\r>"
        val codes = Elm327Protocol.parseStoredDtcs(raw).getOrThrow().map { it.code }
        assertEquals(listOf("P0133", "P0300", "P0171", "P0420"), codes)
    }

    @Test
    fun parseStoredDtcs_legacyOneDtc_zeroTail_isNotACount() {
        val codes = Elm327Protocol.parseStoredDtcs("43 01 33 00 00 00 00\r>").getOrThrow().map { it.code }
        assertEquals(listOf("P0133"), codes)
    }

    @Test
    fun parseStoredDtcs_canMultiframe_aaPadding() {
        val raw = "00A\r0:43040133030001\r1:710420AAAAAAAA\r\r>"
        val codes = Elm327Protocol.parseStoredDtcs(raw).getOrThrow().map { it.code }
        assertEquals(listOf("P0133", "P0300", "P0171", "P0420"), codes)
    }

    @Test
    fun parseStoredDtcs_canMultiframe_55PaddingSpaced() {
        val raw = "00A\r0: 43 04 01 33 03 00 01\r1: 71 04 20 55 55 55 55\r\r>"
        val codes = Elm327Protocol.parseStoredDtcs(raw).getOrThrow().map { it.code }
        assertEquals(listOf("P0133", "P0300", "P0171", "P0420"), codes)
    }

    @Test
    fun parseStoredDtcs_headerCollision_withoutZeroTail() {
        val codes = Elm327Protocol.parseStoredDtcs("430243000133").getOrThrow().map { it.code }
        assertEquals(listOf("C0300", "P0133"), codes)
    }

    @Test
    fun parseStoredDtcs_separateShortFrames_andEmpty() {
        val codes = Elm327Protocol.parseStoredDtcs("43010133\r4300").getOrThrow().map { it.code }
        assertEquals(listOf("P0133"), codes)
        assertTrue(Elm327Protocol.parseStoredDtcs("4300").getOrThrow().isEmpty())
    }

    @Test
    fun parseStoredDtcs_legacyTwoLines_secondHasZeroTail() {
        val raw = "43 01 33 03 00 01 71\r43 04 20 00 00 00 00"
        val codes = Elm327Protocol.parseStoredDtcs(raw).getOrThrow().map { it.code }
        assertEquals(listOf("P0133", "P0300", "P0171", "P0420"), codes)
    }

    @Test
    fun parsePendingDtcs_legacyEmpty_isEmpty() {
        assertTrue(Elm327Protocol.parsePendingDtcs("47 00 00 00 00 00 00").getOrThrow().isEmpty())
    }

    @Test
    fun parseStoredDtcs_ath1MultiFrame_aaPadding() {
        val raw = "7E8 10 0A 43 04 01 33 03 00\r7E8 21 01 71 04 20 AA AA AA"
        val codes = Elm327Protocol.parseStoredDtcs(raw).getOrThrow().map { it.code }
        assertEquals(listOf("P0133", "P0300", "P0171", "P0420"), codes)
    }

    @Test
    fun parseMonitorStatus_compression_layout() {
        // B3 set → compression; B = 0x08 | 0x07 avail = 0x0F
        val raw = "41 01 00 0F 01 00"
        val status = Elm327Protocol.parseMonitorStatus(raw, 0x01).getOrThrow()
        assertTrue(!status.sparkIgnition)
        assertTrue(status.monitors.any { it.id == ObdMonitorStatus.COMP_NMHC && it.available })
    }
}

class ObdDtcCatalogTest {
    @Test
    fun parseTsv_andLookup() {
        ObdDtcCatalog.resetForTests()
        ObdDtcCatalog.loadForTests(
            sequenceOf(
                "P0301\tCylinder 1 Misfire Detected",
                "P0420\tCatalyst System Efficiency Below Threshold (Bank 1)",
                "# comment",
                "badline",
            ),
        )
        assertEquals("Cylinder 1 Misfire Detected", ObdDtcCatalog.description("p0301"))
        assertEquals(null, ObdDtcCatalog.description("P9999"))
        ObdDtcCatalog.resetForTests()
    }

    @Test
    fun assetPath_isExplicitPerFlavor_andUnknownFallsBackToEnglish() {
        assertEquals(ObdDtcCatalog.ASSET_RU, ObdDtcCatalog.assetPathForFlavor("ru"))
        assertEquals(ObdDtcCatalog.ASSET_EN, ObdDtcCatalog.assetPathForFlavor("en"))
        assertEquals(ObdDtcCatalog.ASSET_RU, ObdDtcCatalog.assetPathForFlavor("RU"))
        assertEquals(ObdDtcCatalog.ASSET_EN, ObdDtcCatalog.assetPathForFlavor("fr"))
        assertEquals(ObdDtcCatalog.ASSET_EN, ObdDtcCatalog.assetPathForFlavor(""))
    }

    @Test
    fun russianAsset_hasTranslatedCommonCodes() {
        val map = loadAsset("dtc_ru.tsv")
        val en = loadAsset("dtc_en.tsv")
        assertTrue(map.size > 1000)
        assertEquals(en.keys, map.keys)
        val p0301 = map["P0301"]
        assertTrue("P0301 missing", !p0301.isNullOrBlank())
        assertTrue("P0301 not RU: $p0301", p0301!!.any { it in '\u0400'..'\u04FF' })
        val p0100 = map["P0100"]!!
        assertTrue(p0100.contains("расход") || p0100.contains("воздух"))
        assertTrue(map["P0300"]!!.lowercase().contains("случайн"))
        assertTrue(map["P0301"]!!.lowercase().contains("цилиндр 1"))
        assertTrue(map["P0302"]!!.lowercase().contains("цилиндр 2"))
        assertTrue(map["P0130"]!!.lowercase().contains("o2") || map["P0130"]!!.contains("кислород"))
        assertTrue(!map["P0130"]!!.lowercase().contains("термостат"))
        assertTrue(map["P0128"]!!.lowercase().contains("термостат"))
        assertTrue(map["P0126"]!!.contains("устойчив"))
        assertTrue(map["P0171"]!!.contains("бедн"))
        assertTrue(map["P0172"]!!.contains("богат"))
        assertTrue(map["P0420"]!!.contains("катализатор"))
        assertTrue(map["P0500"]!!.contains("скорост"))
        assertTrue(map["P0700"]!!.contains("АКПП"))
        for (code in listOf("P0030", "P0615", "P0627", "P0645", "P0691")) {
            val text = map[code]
            assertTrue("$code missing", !text.isNullOrBlank())
            assertTrue("$code not RU: $text", text!!.any { it in '\u0400'..'\u04FF' })
        }
    }

    @Test
    fun englishAsset_p0DescriptionsSitOnSaeCodes() {
        val map = loadAsset("dtc_en.tsv")
        fun has(code: String, vararg needles: String) {
            val text = map[code]
            assertTrue("$code missing", !text.isNullOrBlank())
            val low = text!!.lowercase()
            for (needle in needles) {
                assertTrue("$code '$text' lacks '$needle'", low.contains(needle))
            }
        }
        has("P0100", "air flow")
        has("P0126", "stable")
        has("P0128", "thermostat")
        has("P0130", "o2", "bank 1", "sensor 1")
        has("P0131", "low")
        has("P0171", "lean")
        has("P0172", "rich")
        has("P0300", "random")
        has("P0301", "cylinder 1")
        has("P0302", "cylinder 2")
        has("P0420", "catalyst", "bank 1")
        has("P0455", "gross leak")
        has("P0500", "vehicle speed")
        has("P0700", "transmission control")
        has("P0030", "heater", "bank 1 sensor 1")
        has("P0363", "fueling")
        has("P0615", "starter")
        has("P0627", "fuel pump")
        has("P0645", "clutch")
        has("P0691", "fan 1")
        assertTrue(!map["P0130"]!!.lowercase().contains("thermostat"))
        assertTrue(!map["P0300"]!!.lowercase().contains("contribution"))
    }

    private fun loadAsset(name: String): Map<String, String> {
        val candidates = listOf(
            java.io.File("src/main/assets/obd/$name"),
            java.io.File("app/src/main/assets/obd/$name"),
        )
        val file = candidates.firstOrNull { it.isFile }
        assertTrue("$name not found in $candidates", file != null)
        return ObdDtcCatalog.parseTsv(file!!.readLines().asSequence())
    }
}

class ObdDtcExportTest {
    @Test
    fun formatText_includesStoredPendingAndFreezeFrame() {
        ObdDtcCatalog.resetForTests()
        ObdDtcCatalog.loadForTests(sequenceOf("P0301\tCylinder 1 Misfire Detected"))
        val text = ObdDtcExport.formatText(
            ObdDtcExport.Snapshot(
                exportedAtMs = 1_700_000_000_000L,
                adapterVersion = "ELM327 v1.5",
                stored = listOf(ObdDtc.fromBytes(0x03, 0x01)!!),
                storedReadAtMs = 1_700_000_000_000L,
                storedRead = true,
                pending = emptyList(),
                pendingReadAtMs = 1_700_000_000_000L,
                pendingRead = true,
                freezeFrameDtc = ObdDtc.fromBytes(0x03, 0x01)!!,
                freezeFrameValues = mapOf(ObdPid.RPM.id to 1726.0),
                freezeFrameReadAtMs = 1_700_000_000_000L,
                freezeFrameRead = true,
                monitorSinceCleared = ObdMonitorStatus(
                    milOn = true,
                    confirmedDtcCount = 1,
                    sparkIgnition = true,
                    monitors = listOf(
                        ObdMonitorItem(ObdMonitorStatus.SPARK_MISFIRE, available = true, complete = true),
                    ),
                ),
                monitorReadAtMs = 1_700_000_000_000L,
                monitorRead = true,
                vin = "WVWZZZ1JZ3W386752",
                vinRead = true,
                permanent = emptyList(),
                permanentRead = true,
                permanentReadAtMs = 1_700_000_000_000L,
            ),
        )
        assertTrue(text.contains("P0301 — Cylinder 1 Misfire Detected"))
        assertTrue(text.contains("Stored (Mode 03)"))
        assertTrue(text.contains("Pending (Mode 07)"))
        assertTrue(text.contains("Permanent (Mode 0A)"))
        assertTrue(text.contains("(none)"))
        assertTrue(text.contains("Freeze frame (Mode 02)"))
        assertTrue(text.contains("rpm=1726"))
        assertTrue(text.contains("ELM327 v1.5"))
        assertTrue(text.contains("Monitor status"))
        assertTrue(text.contains("MIL: ON"))
        assertTrue(text.contains("VIN: WVWZZZ1JZ3W386752"))
        ObdDtcCatalog.resetForTests()
    }

    @Test
    fun formatFreezeFrameLine_usesAccuracyAndUnit() {
        val line = ObdDtcExport.formatFreezeFrameLine(ObdPid.MAF.id, 3.449, "g/s")
        val number = valueToString(3.449, accuracy = ObdPid.MAF.defaultAccuracy)
        assertEquals("maf=$number g/s", line)
        val bare = ObdDtcExport.formatFreezeFrameLine("not_a_pid", 1.5, null)
        assertEquals("not_a_pid=${valueToString(1.5, accuracy = 1)}", bare)
    }

    @Test
    fun fileName_hasPrefixAndTxt() {
        val name = ObdDtcExport.fileName(1_700_000_000_000L)
        assertTrue(name.startsWith(ObdDtcExport.FILE_PREFIX))
        assertTrue(name.endsWith(".${ObdDtcExport.FILE_EXTENSION}"))
    }
}

class ObdDtcTest {
    @Test
    fun fromBytes_p0301() {
        val dtc = ObdDtc.fromBytes(0x03, 0x01)!!
        assertEquals("P0301", dtc.code)
    }

    @Test
    fun fromBytes_c0035() {
        val dtc = ObdDtc.fromBytes(0x40, 0x35)!!
        assertEquals("C0035", dtc.code)
    }

    @Test
    fun fromBytes_zeroPadding_isNull() {
        assertNull(ObdDtc.fromBytes(0, 0))
    }
}

class ObdPidTest {
    @Test
    fun normalizeId_unknownFallsBackToRpm() {
        assertEquals(ObdPid.RPM.id, ObdPid.normalizeId("not_a_pid"))
    }

    @Test
    fun fromId_roundTrip() {
        for (pid in ObdPid.entries) {
            assertEquals(pid, ObdPid.fromId(pid.id))
        }
    }
}
