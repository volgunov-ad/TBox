package vad.dashing.tbox.phoneble

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import vad.dashing.tbox.automation.AutomationAction
import vad.dashing.tbox.automation.AutomationBuiltinActionType
import vad.dashing.tbox.automation.AutomationCanValueCodec
import vad.dashing.tbox.esp.EspCompanionProtocol
import vad.dashing.tbox.mbcan.MbCanKnownVehiclePropertyId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class PhoneBleCodecTest {
    private val id = byteArrayOf(0x0A, 0x1B, 0x2C, 0x3D)
    private val key = ByteArray(16) { (it + 1).toByte() }

    @Test
    fun pairRoundTrip_keepsKeyAndRussianName() {
        val packet = PhoneBleCodec.pairPacket(id, key, "Телефон")
        assertTrue(packet.size <= 47)
        val material = PhoneBleCodec.parsePair(packet)
        assertNotNull(material)
        assertTrue(key.contentEquals(material!!.key))
        assertTrue(id.contentEquals(material.id))
        assertEquals("Телефон", material.name)
    }

    @Test
    fun pairLongName_truncatedOnUtf8Boundary() {
        val name = "Я".repeat(20)
        val packet = PhoneBleCodec.pairPacket(id, key, name)
        val material = PhoneBleCodec.parsePair(packet)
        assertEquals("Я".repeat(13), material!!.name)
        assertTrue(key.contentEquals(material.key))
    }

    @Test
    fun sealedCommand_roundTrip_andRejectsWrongKey() {
        val body = PhoneBleCodec.commandBody(PhoneBleCodec.OP_TEMP_LEFT, 0, 230)
        val packet = PhoneBleCodec.seal(key, PhoneBleCodec.TYPE_CMD, id, 7, body)
        assertEquals(PhoneBleCodec.PAYLOAD_MAX, packet.size)
        assertEquals(PhoneBleCodec.SEALED_LEN, packet.size)
        val open = PhoneBleCodec.open(key, packet)
        assertNotNull(open)
        assertEquals(7L, open!!.counter)
        assertEquals(PhoneBleCodec.OP_TEMP_LEFT, PhoneBleCodec.readCommand(open.body)!!.op)
        assertEquals(230, PhoneBleCodec.readCommand(open.body)!!.arg)
        val other = key.copyOf()
        other[0] = 0
        assertNull(PhoneBleCodec.open(other, packet))
        assertTrue(PhoneBleCodec.counterAccepted(0, 7))
        assertFalse(PhoneBleCodec.counterAccepted(7, 7))
    }

    @Test
    fun snapshotPages_roundTrip() {
        val snap = PhoneBleCodec.Snapshot(
            leftTenths = 230,
            rightTenths = 225,
            fan = 3,
            mode = 2,
            auto = 1,
            blow = 1,
            sync = 0,
            recirc = 1,
            front = 1,
            ac = 0,
            climateLayout = PhoneBleCodec.CLIMATE_LAYOUT_DUAL,
            frontWindscreenHeat = 1,
            rearDefroster = 0,
            seats = listOf(2, 1, 1, 1),
            volume = 10,
            gen = 4,
        )
        var merged = PhoneBleCodec.Snapshot()
        PhoneBleCodec.snapshotBodies(4, snap).forEach { body ->
            val packet = PhoneBleCodec.seal(key, PhoneBleCodec.TYPE_SNAP, id, 9, body)
            merged = PhoneBleCodec.overlaySnapshot(merged, PhoneBleCodec.open(key, packet)!!.body)
        }
        assertEquals(230, merged.leftTenths)
        assertEquals(225, merged.rightTenths)
        assertEquals(3, merged.fan)
        assertEquals(2, merged.mode)
        assertEquals(1, merged.auto)
        assertEquals(0, merged.sync)
        assertEquals(1, merged.recirc)
        assertEquals(1, merged.front)
        assertEquals(0, merged.ac)
        assertEquals(PhoneBleCodec.CLIMATE_LAYOUT_DUAL, merged.climateLayout)
        assertEquals(1, merged.frontWindscreenHeat)
        assertEquals(0, merged.rearDefroster)
        assertEquals(listOf(2, 1, 1, 1), merged.seats)
        assertEquals(10, merged.volume)
        assertEquals(4, merged.gen)
    }

    @Test
    fun page1_glassHeat_packAndMissing() {
        val both = PhoneBleCodec.Snapshot(frontWindscreenHeat = 1, rearDefroster = 0, gen = 1)
        val page1 = PhoneBleCodec.snapshotBodies(1, both).first { it[0].toInt() == 1 }
        assertEquals(0x01, page1[10].toInt() and 0xFF)
        val merged = PhoneBleCodec.overlaySnapshot(PhoneBleCodec.Snapshot(), page1)
        assertEquals(1, merged.frontWindscreenHeat)
        assertEquals(0, merged.rearDefroster)

        val frontOnly = PhoneBleCodec.Snapshot(frontWindscreenHeat = 0, gen = 2)
        val frontBody = PhoneBleCodec.snapshotBodies(2, frontOnly).first { it[0].toInt() == 1 }
        assertEquals(0xF0, frontBody[10].toInt() and 0xFF)
        val frontMerged = PhoneBleCodec.overlaySnapshot(PhoneBleCodec.Snapshot(), frontBody)
        assertEquals(0, frontMerged.frontWindscreenHeat)
        assertNull(frontMerged.rearDefroster)

        val missingBody = page1.copyOf()
        missingBody[10] = PhoneBleCodec.MISSING_U8.toByte()
        val missing = PhoneBleCodec.overlaySnapshot(PhoneBleCodec.Snapshot(), missingBody)
        assertNull(missing.frontWindscreenHeat)
        assertNull(missing.rearDefroster)
    }

    @Test
    fun page1_climateLayout_missingIsNull_zeroIsOrdinary() {
        val dual = PhoneBleCodec.Snapshot(climateLayout = PhoneBleCodec.CLIMATE_LAYOUT_DUAL, gen = 1)
        val page1 = PhoneBleCodec.snapshotBodies(1, dual).first { it[0].toInt() == 1 }
        assertEquals(PhoneBleCodec.CLIMATE_LAYOUT_DUAL, page1[9].toInt() and 0xFF)

        val missingBody = page1.copyOf()
        missingBody[9] = PhoneBleCodec.MISSING_U8.toByte()
        assertNull(PhoneBleCodec.overlaySnapshot(PhoneBleCodec.Snapshot(), missingBody).climateLayout)

        val ordinaryBody = page1.copyOf()
        ordinaryBody[9] = PhoneBleCodec.CLIMATE_LAYOUT_ORDINARY.toByte()
        assertEquals(
            PhoneBleCodec.CLIMATE_LAYOUT_ORDINARY,
            PhoneBleCodec.overlaySnapshot(PhoneBleCodec.Snapshot(), ordinaryBody).climateLayout,
        )
    }

    @Test
    fun newGenerationKeepsFieldsOfPagesNotYetReceived() {
        val old = PhoneBleCodec.Snapshot(
            leftTenths = 230,
            fan = 3,
            mode = 2,
            seats = listOf(2, 1, 1, 1),
            volume = 10,
            gen = 4,
        )
        val next = PhoneBleCodec.Snapshot(leftTenths = 235, fan = 4, gen = 5)
        val page0 = PhoneBleCodec.snapshotBodies(5, next)[0]
        val merged = PhoneBleCodec.overlaySnapshot(old, page0)
        assertEquals(235, merged.leftTenths)
        assertEquals(4, merged.fan)
        assertEquals(2, merged.mode)
        assertEquals(listOf(2, 1, 1, 1), merged.seats)
        assertEquals(10, merged.volume)
        assertEquals(5, merged.gen)
    }

    @Test
    fun textHash_matchesFirmwareVectors() {
        assertEquals(0, PhoneBleCodec.textHash(ByteArray(0)))
        assertEquals(0xCD20, PhoneBleCodec.textHash("a".toByteArray()))
        assertEquals(0x5D1C, PhoneBleCodec.textHash(PhoneBleCodec.textBytes("Песня", "Artist")))
    }

    @Test
    fun nowPlaying_assemblesTextAndSkipsItWhenPhoneHasIt() {
        val title = "Очень длинное название песни, чтобы не влезть"
        val snap = PhoneBleCodec.Snapshot(
            volume = 7,
            playing = 1,
            positionMs = 61_500,
            durationMs = 215_000,
            title = title,
            artist = "Исполнитель",
        )
        val assembler = PhoneBleCodec.SnapshotAssembler()
        val bodies = PhoneBleCodec.snapshotBodies(3, snap)
        assertTrue(bodies.size > 5)
        bodies.forEach { body ->
            val type = PhoneBleCodec.snapType(body[0].toInt())
            val packet = PhoneBleCodec.seal(key, type, id, 9, body)
            val open = PhoneBleCodec.open(key, packet)!!
            assertTrue(PhoneBleCodec.isSnapType(open.type))
            assembler.accept(open.type, open.body)
        }
        val got = assembler.snapshot
        assertEquals(1, got.playing)
        assertEquals(61_000L, got.positionMs)
        assertEquals(215_000L, got.durationMs)
        assertEquals(PhoneBleCodec.clipText(title, PhoneBleCodec.TITLE_MAX), got.title)
        assertEquals("Исполнитель", got.artist)
        assertEquals(7, got.volume)
        assertTrue(got.textHash != 0)

        val again = PhoneBleCodec.snapshotBodies(4, snap.copy(playing = 0), got.textHash)
        assertEquals(PhoneBleCodec.pagesForGroups(0), again.map { it[0].toInt() })
        again.forEach { assembler.accept(PhoneBleCodec.snapType(it[0].toInt()), it) }
        assertEquals(0, assembler.snapshot.playing)
        assertEquals("Исполнитель", assembler.snapshot.artist)
    }

    @Test
    fun nowPlaying_keepsOldTextUntilAllPagesArrive_andClearsOnEmpty() {
        val assembler = PhoneBleCodec.SnapshotAssembler()
        fun feed(bodies: List<ByteArray>) =
            bodies.forEach { assembler.accept(PhoneBleCodec.snapType(it[0].toInt()), it) }
        feed(PhoneBleCodec.snapshotBodies(1, PhoneBleCodec.Snapshot(title = "Old", artist = "A")))
        assertEquals("Old", assembler.snapshot.title)

        val next = PhoneBleCodec.snapshotBodies(2, PhoneBleCodec.Snapshot(title = "New song title here"))
        feed(next.dropLast(1))
        assertEquals("Old", assembler.snapshot.title)
        feed(next.takeLast(1))
        assertEquals("New song title here", assembler.snapshot.title)
        assertNull(assembler.snapshot.artist)

        feed(PhoneBleCodec.snapshotBodies(3, PhoneBleCodec.Snapshot(playing = 0)))
        assertNull(assembler.snapshot.title)
        assertEquals(0, assembler.snapshot.textHash)
    }

    @Test
    fun nowPlaying_rejectsPageSealedUnderAnotherType() {
        val assembler = PhoneBleCodec.SnapshotAssembler()
        val media = PhoneBleCodec.snapshotBodies(1, PhoneBleCodec.Snapshot(playing = 1))[PhoneBleCodec.PAGE_MEDIA]
        assembler.accept(PhoneBleCodec.TYPE_SNAP, media)
        assertNull(assembler.snapshot.playing)
        assembler.accept(PhoneBleCodec.snapType(PhoneBleCodec.PAGE_MEDIA), media)
        assertEquals(1, assembler.snapshot.playing)
    }

    @Test
    fun bodyAndCabinPages_roundTrip() {
        val snap = PhoneBleCodec.Snapshot(
            windows = listOf(0, PhoneBleCodec.WINDOW_BETWEEN, 80, null),
            sunroof = PhoneBleCodec.ROOF_TILT,
            sunshade = 50,
            android10 = false,
            outsideTenths = -125,
            insideTenths = 214,
        )
        val assembler = PhoneBleCodec.SnapshotAssembler()
        PhoneBleCodec.snapshotBodies(2, snap, groups = PhoneBleCodec.GROUP_WINDOWS).forEach { body ->
            val type = PhoneBleCodec.snapType(body[0].toInt())
            val open = PhoneBleCodec.open(key, PhoneBleCodec.seal(key, type, id, 3, body))!!
            assembler.accept(open.type, open.body)
        }
        val got = assembler.snapshot
        assertEquals(listOf(0, PhoneBleCodec.WINDOW_BETWEEN, 80, null), got.windows)
        assertEquals(PhoneBleCodec.ROOF_TILT, got.sunroof)
        assertEquals(50, got.sunshade)
        assertEquals(false, got.android10)
        assertEquals(-125, got.outsideTenths)
        assertEquals(214, got.insideTenths)
        assertNull(got.leftTenths)
        assertTrue(PhoneBleCodec.windowOpen(PhoneBleCodec.WINDOW_BETWEEN))
        assertTrue(PhoneBleCodec.windowOpen(20))
        assertFalse(PhoneBleCodec.windowOpen(0))
        assertFalse(PhoneBleCodec.windowOpen(null))
    }

    @Test
    fun refreshGroups_selectPagesAndAlwaysCabin() {
        val body = PhoneBleCodec.refreshBody(0x1234, PhoneBleCodec.GROUP_SEATS)
        assertEquals(0x1234, PhoneBleCodec.readRefreshTextHash(body))
        assertEquals(PhoneBleCodec.GROUP_SEATS, PhoneBleCodec.readRefreshGroups(body))
        assertEquals(listOf(2, PhoneBleCodec.PAGE_CABIN), PhoneBleCodec.pagesForGroups(PhoneBleCodec.GROUP_SEATS))
        assertEquals(listOf(0, 1, 2, 3, 4, 5, 6), PhoneBleCodec.pagesForGroups(0))
        assertEquals(0, PhoneBleCodec.readRefreshGroups(ByteArray(2)))
        assertEquals(listOf(PhoneBleCodec.PAGE_CABIN), PhoneBleCodec.pagesForGroups(PhoneBleCodec.GROUP_HEADER))
        val seatsOnly = PhoneBleCodec.snapshotBodies(
            1,
            PhoneBleCodec.Snapshot(title = "Song"),
            groups = PhoneBleCodec.GROUP_SEATS,
        )
        assertEquals(listOf(2, PhoneBleCodec.PAGE_CABIN), seatsOnly.map { it[0].toInt() })
    }

    @Test
    fun hostMapsWindowsRoofAndShade() {
        val hu = JSONObject(
            """
            {"signals":[
              {"id":"window_front_left","available":true,"value":"open"},
              {"id":"window_front_right","available":true,"value":"20%"},
              {"id":"window_rear_left","available":true,"value":"0%"},
              {"id":"window_rear_right","available":false,"value":null},
              {"id":"sunroof","available":true,"value":"tilt"},
              {"id":"sunshade","available":true,"value":"80%"},
              {"id":"outside_temperature","available":true,"value":-3.5}
            ]}
            """.trimIndent(),
        )
        val tbox = JSONObject(
            """
            {"signals":[
              {"id":"outside_temperature","available":true,"value":-4.0},
              {"id":"inside_temperature","available":true,"value":21.4}
            ]}
            """.trimIndent(),
        )
        val snap = PhoneCompanionHost.snapshotFromSignals(hu, JSONObject(), tbox, android10 = true)
        assertEquals(listOf(PhoneBleCodec.WINDOW_BETWEEN, 20, 0, null), snap.windows)
        assertEquals(PhoneBleCodec.ROOF_TILT, snap.sunroof)
        assertEquals(80, snap.sunshade)
        assertEquals(-35, snap.outsideTenths)
        assertEquals(214, snap.insideTenths)
        val line = JSONObject(EspCompanionProtocol.encodePhoneSnap(1, snap))
        assertEquals(PhoneBleCodec.WIRE_WINDOW_BETWEEN, line.getInt("w0"))
        assertEquals(20, line.getInt("w1"))
        assertFalse(line.has("w3"))
        assertEquals(102, line.getInt("roof"))
        assertEquals(10, line.getInt("hu"))
        assertEquals(-35, line.getInt("out"))
        assertEquals(214, line.getInt("in"))
    }

    @Test
    fun hostMapsWindowRoofShadeCommands() {
        val comfort = PhoneCompanionHost.toAction(PhoneBleCodec.OP_WINDOW, 1, PhoneBleCodec.WINDOW_CMD_COMFORT)
            as AutomationAction.CanCommand
        assertEquals(MbCanKnownVehiclePropertyId.WINDOW_FR_POS, comfort.propertyId)
        assertEquals(AutomationCanValueCodec.KEY_COMFORT_OPEN, comfort.valueKey)
        assertEquals(80, comfort.value)
        val all = PhoneCompanionHost.toAction(PhoneBleCodec.OP_WINDOW, PhoneBleCodec.WINDOW_ALL, PhoneBleCodec.WINDOW_CMD_CLOSE)
            as AutomationAction.CanCommand
        assertEquals(MbCanKnownVehiclePropertyId.WINDOW_POS, all.propertyId)
        assertEquals(AutomationCanValueCodec.KEY_CLOSE, all.valueKey)
        assertNull(PhoneCompanionHost.toAction(PhoneBleCodec.OP_WINDOW, 5, 0))
        assertNull(PhoneCompanionHost.toAction(PhoneBleCodec.OP_WINDOW, 0, 4))

        val tilt = PhoneCompanionHost.toAction(PhoneBleCodec.OP_SUNROOF, 0, PhoneBleCodec.ROOF_TILT)
            as AutomationAction.CanCommand
        assertEquals(MbCanKnownVehiclePropertyId.SUNROOF_CONTROL, tilt.propertyId)
        assertEquals(MbCanKnownVehiclePropertyId.SUNROOF_TILT, tilt.value)
        val roof = PhoneCompanionHost.toAction(PhoneBleCodec.OP_SUNROOF, 0, 50) as AutomationAction.CanCommand
        assertEquals(6, roof.value)
        val shade = PhoneCompanionHost.toAction(PhoneBleCodec.OP_SUNSHADE, 0, 100) as AutomationAction.CanCommand
        assertEquals(MbCanKnownVehiclePropertyId.SUNSHADE_POS, shade.propertyId)
        assertEquals(11, shade.value)
        assertNull(PhoneCompanionHost.toAction(PhoneBleCodec.OP_SUNSHADE, 0, PhoneBleCodec.ROOF_TILT))
        assertNull(PhoneCompanionHost.toAction(PhoneBleCodec.OP_SUNROOF, 0, 25))
    }

    @Test
    fun clipText_dropsControlCharsAndCutsOnUtf8Boundary() {
        assertEquals("ab", PhoneBleCodec.clipText("a\nb", 10))
        assertEquals("Я".repeat(5), PhoneBleCodec.clipText("Я".repeat(10), 11))
    }

    @Test
    fun hostMapsSignalsAndVolumeCommand() {
        val hu = JSONObject(
            """
            {"signals":[
              {"id":"hvac_temperature_left","available":true,"value":23.0},
              {"id":"hvac_temperature_right","available":true,"value":22.5},
              {"id":"hvac_fan_speed","available":true,"value":3},
              {"id":"hvac_auto","available":true,"value":"on"},
              {"id":"hvac_sync","available":true,"value":"off"},
              {"id":"hvac_recirculation","available":true,"value":"on"},
              {"id":"hvac_front_off","available":true,"value":"on"},
              {"id":"hvac_power","available":true,"value":"off"},
              {"id":"front_windscreen_heat","available":true,"value":"on"},
              {"id":"hvac_rear_defroster","available":true,"value":"off"},
              {"id":"hvac_fan_direction","available":true,"value":"face"},
              {"id":"hvac_custom_mode","available":true,"value":"comfort"},
              {"id":"front_left_seat_mode","available":true,"value":"heat_1"},
              {"id":"front_right_seat_mode","available":true,"value":"off"},
              {"id":"rear_left_seat_mode","available":true,"value":"off"},
              {"id":"rear_right_seat_mode","available":true,"value":"off"}
            ]}
            """.trimIndent(),
        )
        val app = JSONObject(
            """
            {"signals":[
              {"id":"hu_media_volume","available":true,"value":11},
              {"id":"media_title","available":true,"value":"Song \"1\"/2"},
              {"id":"media_artist","available":true,"value":"Band"},
              {"id":"media_playing","available":true,"value":"on"},
              {"id":"media_position_ms","available":true,"value":12345.0},
              {"id":"media_duration_ms","available":true,"value":200000.0}
            ]}
            """.trimIndent(),
        )
        val snap = PhoneCompanionHost.snapshotFromSignals(hu, app)
        assertEquals(230, snap.leftTenths)
        assertEquals(225, snap.rightTenths)
        assertEquals(2, snap.mode)
        assertEquals(1, snap.auto)
        assertEquals(0, snap.sync)
        assertEquals(1, snap.recirc)
        assertEquals(0, snap.front)
        assertEquals(0, snap.ac)
        assertEquals(1, snap.frontWindscreenHeat)
        assertEquals(0, snap.rearDefroster)
        // Runtime default ClimateControlType.DUAL_ZONE → BLE wire 2.
        assertEquals(PhoneBleCodec.CLIMATE_LAYOUT_DUAL, snap.climateLayout)
        assertEquals(2, snap.seats[0])
        assertEquals(11, snap.volume)
        assertEquals(1, snap.playing)
        assertEquals(12_345L, snap.positionMs)
        assertEquals(200_000L, snap.durationMs)
        assertEquals("Song \"1\"/2", snap.title)
        assertEquals("Band", snap.artist)
        val line = EspCompanionProtocol.encodePhoneSnap(4, snap)
        assertTrue(line.contains("\"t\":\"phoneSnap\""))
        assertTrue(line.contains("\"left\":230"))
        assertTrue(line.contains("\"recirc\":1"))
        assertTrue(line.contains("\"front\":0"))
        assertTrue(line.contains("\"ac\":0"))
        assertTrue(line.contains("\"layout\":2"))
        assertTrue(line.contains("\"glass\":1"))
        assertTrue(line.contains("\"play\":1"))
        assertTrue(line.contains("\"pos\":12345"))
        assertTrue(line.contains("\"dur\":200000"))
        assertEquals("Song \"1\"/2", JSONObject(line).getString("title"))
        assertEquals("Band", JSONObject(line).getString("artist"))
        assertEquals(2, JSONObject(line).getInt("layout"))
        assertEquals(0x01, JSONObject(line).getInt("glass"))
        assertFalse(line.contains("key"))
        val action = PhoneCompanionHost.toAction(PhoneBleCodec.OP_VOLUME, 0, 0)
        val builtin = action as AutomationAction.Builtin
        assertEquals(AutomationBuiltinActionType.SET_MEDIA_VOLUME, builtin.type)
        assertEquals(0, builtin.intValue)
    }

    @Test
    fun hostRejectsOutOfRangeArguments() {
        assertNotNull(PhoneCompanionHost.toAction(PhoneBleCodec.OP_TEMP_LEFT, 0, 225))
        assertNull(PhoneCompanionHost.toAction(PhoneBleCodec.OP_TEMP_LEFT, 0, 227))
        assertNull(PhoneCompanionHost.toAction(PhoneBleCodec.OP_TEMP_RIGHT, 0, 310))
        assertNull(PhoneCompanionHost.toAction(PhoneBleCodec.OP_FAN, 0, 8))
        assertNull(PhoneCompanionHost.toAction(PhoneBleCodec.OP_BLOW, 0, 0))
        assertNull(PhoneCompanionHost.toAction(PhoneBleCodec.OP_MODE, 0, 4))
        assertNull(PhoneCompanionHost.toAction(PhoneBleCodec.OP_AUTO, 0, 2))
        val recirc = PhoneCompanionHost.toAction(PhoneBleCodec.OP_RECIRC, 0, 1) as AutomationAction.CanCommand
        assertEquals(MbCanKnownVehiclePropertyId.HVAC_AIR_RECIRCULATION, recirc.propertyId)
        assertEquals(AutomationCanValueCodec.KEY_ON, recirc.valueKey)
        val front = PhoneCompanionHost.toAction(PhoneBleCodec.OP_FRONT, 0, 1) as AutomationAction.CanCommand
        assertEquals(MbCanKnownVehiclePropertyId.HVAC_FRONT_OFF, front.propertyId)
        assertEquals(AutomationCanValueCodec.KEY_ON, front.valueKey)
        val ac = PhoneCompanionHost.toAction(PhoneBleCodec.OP_AC, 0, 0) as AutomationAction.CanCommand
        assertEquals(MbCanKnownVehiclePropertyId.HVAC_POWER, ac.propertyId)
        assertEquals(AutomationCanValueCodec.KEY_OFF, ac.valueKey)
        assertNull(PhoneCompanionHost.toAction(PhoneBleCodec.OP_AC, 0, 2))
        val frontHeat = PhoneCompanionHost.toAction(
            PhoneBleCodec.OP_FRONT_WINDSCREEN_HEAT,
            0,
            1,
        ) as AutomationAction.CanCommand
        assertEquals(MbCanKnownVehiclePropertyId.FRONT_WINDSCREEN_HEAT_SWITCH, frontHeat.propertyId)
        assertEquals(AutomationCanValueCodec.KEY_ON, frontHeat.valueKey)
        val rearHeat = PhoneCompanionHost.toAction(
            PhoneBleCodec.OP_REAR_DEFROSTER,
            0,
            0,
        ) as AutomationAction.CanCommand
        assertEquals(MbCanKnownVehiclePropertyId.HVAC_DEFROSTER_SWITCH, rearHeat.propertyId)
        assertEquals(AutomationCanValueCodec.KEY_OFF, rearHeat.valueKey)
        assertNull(PhoneCompanionHost.toAction(PhoneBleCodec.OP_FRONT_WINDSCREEN_HEAT, 0, 2))
        assertNull(PhoneCompanionHost.toAction(PhoneBleCodec.OP_REAR_DEFROSTER, 0, 2))
        assertNotNull(PhoneCompanionHost.toAction(PhoneBleCodec.OP_SEAT, 0, 7))
        assertNull(PhoneCompanionHost.toAction(PhoneBleCodec.OP_SEAT, 2, 5))
        assertNull(PhoneCompanionHost.toAction(PhoneBleCodec.OP_SEAT, 4, 1))
        assertNull(PhoneCompanionHost.toAction(PhoneBleCodec.OP_VOLUME, 0, 32))
        assertNull(PhoneCompanionHost.toAction(PhoneBleCodec.OP_VOLUME, 0, -1))
        assertNull(PhoneCompanionHost.toAction(99, 0, 0))
    }

    @Test
    fun telemetryPackets_andSlidingReplayWindow_roundTrip() {
        val loc = PhoneBleCodec.PhoneLocation(
            gen = 42,
            latitude = 56.326887,
            longitude = 44.005986,
            horizontalAccuracyM = 4.25f,
            altitudeM = 142f,
            speedKmh = 72.0f,
            bearingDeg = 215.45f,
            usedSatellites = 11,
            visibleSatellites = 15,
            fixAgeMs = 120,
            locateStatus = true,
        )
        val (posBody, motionBody) = PhoneBleCodec.locBodies(42, loc)
        val posSealed = PhoneBleCodec.seal(key, PhoneBleCodec.TYPE_LOC_POS, id, 10, posBody)
        val motionSealed = PhoneBleCodec.seal(key, PhoneBleCodec.TYPE_LOC_MOTION, id, 11, motionBody)
        val assembler = PhoneBleCodec.LocAssembler()
        val openPos = PhoneBleCodec.open(key, posSealed)!!
        assertNull(assembler.accept(openPos.type, openPos.body))
        val openMotion = PhoneBleCodec.open(key, motionSealed)!!
        val assembled = assembler.accept(openMotion.type, openMotion.body)
        assertNotNull(assembled)
        assertEquals(42, assembled!!.gen)
        assertEquals(56.326887, assembled.latitude, 1e-6)
        assertEquals(44.005986, assembled.longitude, 1e-6)
        assertEquals(4.25f, assembled.horizontalAccuracyM!!, 0.02f)
        assertEquals(142f, assembled.altitudeM!!, 0.5f)
        assertEquals(72.0f, assembled.speedKmh!!, 0.1f)
        assertEquals(215.45f, assembled.bearingDeg!!, 0.05f)
        assertEquals(11, assembled.usedSatellites)
        assertEquals(15, assembled.visibleSatellites)
        assertEquals(120, assembled.fixAgeMs)

        val (noSpeedPos, noSpeedMotion) = PhoneBleCodec.locBodies(43, loc.copy(gen = 43, speedKmh = null))
        val noSpeedAssembler = PhoneBleCodec.LocAssembler()
        noSpeedAssembler.accept(PhoneBleCodec.TYPE_LOC_POS, noSpeedPos)
        assertNull(noSpeedAssembler.accept(PhoneBleCodec.TYPE_LOC_MOTION, noSpeedMotion)!!.speedKmh)

        val yaw = PhoneBleCodec.PhoneYawSample(
            dtMs = 150,
            dPsiDeg = -3.45f,
            monoLowMs = 0xBEEF,
            mountStable = true,
            mountMoved = false,
            gravDeltaMg = 18,
        )
        val yawOpen = PhoneBleCodec.open(
            key,
            PhoneBleCodec.seal(key, PhoneBleCodec.TYPE_YAW, id, 12, PhoneBleCodec.yawBody(yaw)),
        )!!
        val decodedYaw = PhoneBleCodec.readYaw(yawOpen.body)!!
        assertEquals(150, decodedYaw.dtMs)
        assertEquals(-3.45f, decodedYaw.dPsiDeg, 0.02f)
        assertEquals(0xBEEF, decodedYaw.monoLowMs)
        assertTrue(decodedYaw.mountStable)
        assertFalse(decodedYaw.mountMoved)
        assertEquals(18, decodedYaw.gravDeltaMg)

        val mag = PhoneBleCodec.PhoneMagSample(
            magneticAzimuthDeg = 312.8f,
            fieldStrengthUt = 48.6f,
            accuracy = 3,
            pitchDeg = -12,
            rollDeg = 4,
            monoLowMs = 0x1234,
            mountMoved = true,
        )
        val magOpen = PhoneBleCodec.open(
            key,
            PhoneBleCodec.seal(key, PhoneBleCodec.TYPE_MAG, id, 13, PhoneBleCodec.magBody(mag)),
        )!!
        val decodedMag = PhoneBleCodec.readMag(magOpen.body)!!
        assertEquals(312.8f, decodedMag.magneticAzimuthDeg, 0.05f)
        assertEquals(48.6f, decodedMag.fieldStrengthUt, 0.15f)
        assertEquals(3, decodedMag.accuracy)
        assertEquals(-12, decodedMag.pitchDeg)
        assertEquals(4, decodedMag.rollDeg)
        assertTrue(decodedMag.mountMoved)

        val ack = PhoneBleCodec.TelemetryAck(
            demandMask = PhoneBleCodec.DEMAND_LOC or PhoneBleCodec.DEMAND_YAW,
            outsideTenths = -55,
            insideTenths = 210,
        )
        val ackOpen = PhoneBleCodec.open(
            key,
            PhoneBleCodec.seal(key, PhoneBleCodec.TYPE_TELEMETRY_ACK, id, 14, PhoneBleCodec.telemetryAckBody(ack)),
        )!!
        val decodedAck = PhoneBleCodec.readTelemetryAck(ackOpen.body)!!
        assertEquals(PhoneBleCodec.DEMAND_LOC or PhoneBleCodec.DEMAND_YAW, decodedAck.demandMask)
        assertEquals(-55, decodedAck.outsideTenths)
        assertEquals(210, decodedAck.insideTenths)

        // Sliding 32-packet anti-replay window accepts out-of-order once and rejects replay
        val w1 = PhoneBleCodec.acceptCounterInWindow(0L, 0L, 10L)!!
        val w2 = PhoneBleCodec.acceptCounterInWindow(w1.first, w1.second, 12L)!!
        val wOutOrder = PhoneBleCodec.acceptCounterInWindow(w2.first, w2.second, 11L)
        assertNotNull(wOutOrder)
        assertNull(PhoneBleCodec.acceptCounterInWindow(wOutOrder!!.first, wOutOrder.second, 11L))
        assertNull(PhoneBleCodec.acceptCounterInWindow(wOutOrder.first, wOutOrder.second, 12L))
    }
}
