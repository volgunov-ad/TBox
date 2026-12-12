package vad.dashing.tbox.esp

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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class EspCompanionProtocolTest {

    @Test
    fun parseHello() {
        val msg = EspCompanionProtocol.parseLine(
            """{"v":1,"t":"hello","fw":"0.3.0","gpioIn":8,"relays":4,"um980":true,"baud":9600}"""
        )
        assertTrue(msg is EspMessage.Hello)
        val hello = msg as EspMessage.Hello
        assertEquals("0.3.0", hello.fw)
        assertEquals(8, hello.gpioInCount)
        assertEquals(4, hello.relayCount)
        assertTrue(hello.um980)
        assertEquals(9600, hello.baud)
        assertFalse(hello.can)
        assertNull(hello.canBackend)
        assertFalse(hello.magSupported)
        assertFalse(hello.mag)
        assertNull(hello.magChip)
        assertTrue(hello.magSeen.isEmpty())
    }

    @Test
    fun parseHelloCanCaps() {
        val msg = EspCompanionProtocol.parseLine(
            """{"v":1,"t":"hello","fw":"0.5.0","gpioIn":4,"relays":2,"um980":true,"baud":115200,""" +
                """"can":true,"canBackend":"mcp2515","canBaud":500000,"canLight":false}""",
        )
        assertTrue(msg is EspMessage.Hello)
        val hello = msg as EspMessage.Hello
        assertTrue(hello.can)
        assertEquals("mcp2515", hello.canBackend)
        assertEquals(500000, hello.canBaud)
        assertFalse(hello.canLight)
        assertFalse(hello.magSupported)
    }

    @Test
    fun parseHelloMagCaps() {
        val msg = EspCompanionProtocol.parseLine(
            """{"v":1,"t":"hello","fw":"0.6.0","gpioIn":4,"relays":2,"um980":true,"baud":115200,""" +
                """"mag":false,"magChip":"rm3100","magSeen":["mmc5983"]}""",
        )
        assertTrue(msg is EspMessage.Hello)
        val hello = msg as EspMessage.Hello
        assertTrue(hello.magSupported)
        assertFalse(hello.mag)
        assertEquals("rm3100", hello.magChip)
        assertEquals(listOf("mmc5983"), hello.magSeen)
    }

    @Test
    fun parseMagAndMagChip() {
        val mag = EspCompanionProtocol.parseLine(
            """{"v":1,"t":"mag","chip":"rm3100","hx":12.4,"hy":-3.1,"hz":41.2,""" +
                """"heading":217.3,"fs":48.2,"ok":true}""",
        ) as EspMessage.Mag
        assertEquals("rm3100", mag.chip)
        assertEquals(12.4f, mag.hx, 0.01f)
        assertEquals(-3.1f, mag.hy, 0.01f)
        assertEquals(41.2f, mag.hz, 0.01f)
        assertEquals(217.3f, mag.headingDeg, 0.01f)
        assertEquals(48.2f, mag.fs, 0.01f)
        assertTrue(mag.ok)

        val ack = EspCompanionProtocol.parseLine(
            """{"v":1,"t":"magChip","chip":"mmc5983","ok":true,"mag":true,"seen":["rm3100","mmc5983"]}""",
        ) as EspMessage.MagChip
        assertEquals("mmc5983", ack.chip)
        assertTrue(ack.ok)
        assertTrue(ack.mag)
        assertEquals(listOf("rm3100", "mmc5983"), ack.seen)
    }

    @Test
    fun parseHelloGnssAutodetect() {
        val msg = EspCompanionProtocol.parseLine(
            """{"v":1,"t":"hello","fw":"0.7.0","gpioIn":4,"relays":2,"gnss":true,""" +
                """"gnssChip":"neo-m8n","gnssModel":"NEO-M8N-0-10","um980":false,"baud":9600,""" +
                """"mag":true,"magChip":"ist8310","magSeen":["ist8310"]}""",
        )
        assertTrue(msg is EspMessage.Hello)
        val hello = msg as EspMessage.Hello
        assertTrue(hello.gnss)
        assertEquals("neo-m8n", hello.gnssChip)
        assertEquals("NEO-M8N-0-10", hello.gnssModel)
        assertFalse(hello.um980)
        assertEquals(9600, hello.baud)
        assertTrue(hello.mag)
        assertEquals("ist8310", hello.magChip)
        assertEquals(listOf("ist8310"), hello.magSeen)
    }

    @Test
    fun isKnownMagChipIncludesIst8310() {
        assertTrue(EspCompanionProtocol.isKnownMagChip("ist8310"))
        assertTrue(EspCompanionProtocol.isKnownMagChip("qmc5883l"))
        assertFalse(EspCompanionProtocol.isKnownMagChip("unknown"))
    }

    @Test
    fun encodeMagChipSet() {
        val line = EspCompanionProtocol.encodeMagChipSet(EspCompanionProtocol.MAG_CHIP_RM3100)
        assertTrue(line.contains("\"t\":\"magChipSet\""))
        assertTrue(line.contains("\"chip\":\"rm3100\""))
        assertTrue(EspCompanionProtocol.isKnownMagChip("RM3100"))
        assertFalse(EspCompanionProtocol.isKnownMagChip("qmc5883"))
    }

    @Test
    fun parseGpsAndMapToLocValues() {
        val msg = EspCompanionProtocol.parseLine(
            """{"v":1,"t":"gps","fix":1,"lat":55.75,"lon":37.61,"alt":150.2,"speedKmh":42.0,"course":180.5,"satsUsed":14,"satsVis":28,"utc":"2026-07-18T12:00:00Z","hdop":1.1,"pdop":1.5,"vdop":2.0}"""
        )
        assertTrue(msg is EspMessage.Gps)
        val gps = msg as EspMessage.Gps
        val loc = EspCompanionProtocol.gpsToLocValues(gps)
        assertTrue(loc.locateStatus)
        assertEquals(55.75, loc.latitude, 1e-6)
        assertEquals(37.61, loc.longitude, 1e-6)
        assertEquals(14, loc.usingSatellites)
        assertEquals(28, loc.visibleSatellites)
        assertEquals(42.0f, loc.speed, 0.01f)
        assertEquals(1.1f, loc.hdop!!, 1e-3f)
        assertEquals(1.5f, loc.pdop!!, 1e-3f)
        assertEquals(2.0f, loc.vdop!!, 1e-3f)
        assertNotNull(loc.utcTime)
    }

    @Test
    fun parseGpsWithHrmsVrms() {
        val msg = EspCompanionProtocol.parseLine(
            """{"v":1,"t":"gps","fix":1,"lat":55.75,"lon":37.61,"alt":150.2,"speedKmh":42.0,"course":180.5,"satsUsed":14,"satsVis":28,"utc":"2026-07-18T12:00:00Z","hdop":1.1,"pdop":1.5,"vdop":2.0,"hrms":0.114,"vrms":0.09}"""
        ) as EspMessage.Gps
        val loc = EspCompanionProtocol.gpsToLocValues(msg)
        assertEquals(0.114f, loc.hrms!!, 1e-3f)
        assertEquals(0.09f, loc.vrms!!, 1e-3f)
        assertEquals(1, loc.fixQuality)
        assertNull(loc.diffAgeSec)
    }

    @Test
    fun parseGpsWithDiffAge() {
        val msg = EspCompanionProtocol.parseLine(
            """{"v":1,"t":"gps","fix":4,"lat":55.75,"lon":37.61,"alt":150.2,"speedKmh":0.0,"course":0.0,"satsUsed":18,"satsVis":28,"utc":"2026-07-18T12:00:00Z","diffAge":0.8}"""
        ) as EspMessage.Gps
        val loc = EspCompanionProtocol.gpsToLocValues(msg)
        assertEquals(4, loc.fixQuality)
        assertEquals(0.8f, loc.diffAgeSec!!, 1e-3f)
    }

    @Test
    fun parseGpsWithoutDopKeepsNull() {
        val msg = EspCompanionProtocol.parseLine(
            """{"v":1,"t":"gps","fix":1,"lat":55.75,"lon":37.61,"alt":150.2,"speedKmh":42.0,"course":180.5,"satsUsed":14,"satsVis":28,"utc":"2026-07-18T12:00:00Z"}"""
        ) as EspMessage.Gps
        val loc = EspCompanionProtocol.gpsToLocValues(msg)
        assertNull(loc.hdop)
        assertNull(loc.pdop)
        assertNull(loc.vdop)
        assertNull(loc.hrms)
        assertNull(loc.vrms)
    }

    @Test
    fun parseGpioRelayHb() {
        assertTrue(
            EspCompanionProtocol.parseLine("""{"v":1,"t":"gpio","mask":5,"ms":1001}""")
                is EspMessage.Gpio
        )
        assertTrue(
            EspCompanionProtocol.parseLine("""{"v":1,"t":"gpioEvent","ch":0,"level":1,"ms":1002}""")
                is EspMessage.GpioEvent
        )
        assertTrue(
            EspCompanionProtocol.parseLine("""{"v":1,"t":"relay","mask":1}""") is EspMessage.Relay
        )
        assertTrue(
            EspCompanionProtocol.parseLine("""{"v":1,"t":"hb","uptimeMs":12345}""")
                is EspMessage.Heartbeat
        )
    }

    @Test
    fun encodeUm980AndReboot() {
        val cmd = EspCompanionProtocol.encodeUm980Cmd("GPGGA 0.5")
        assertTrue(cmd.contains("\"t\":\"um980Cmd\""))
        assertTrue(cmd.contains("\"cmd\":\"GPGGA 0.5\""))
        assertTrue(cmd.endsWith("\n"))
        assertTrue(EspCompanionProtocol.encodeReboot().contains("\"t\":\"reboot\""))
        val baud = EspCompanionProtocol.encodeUm980Baud(9600)
        assertTrue(baud.contains("\"t\":\"um980Baud\""))
        assertTrue(baud.contains("\"baud\":9600"))
    }

    @Test
    fun parseUm980RspAndRebootAck() {
        val rsp = EspCompanionProtocol.parseLine(
            """{"v":1,"t":"um980Rsp","cmd":"CONFIG","lines":["${'$'}command,CONFIG","OK"],"ok":true}"""
        )
        assertTrue(rsp is EspMessage.Um980Rsp)
        val um = rsp as EspMessage.Um980Rsp
        assertEquals("CONFIG", um.cmd)
        assertEquals(2, um.lines.size)
        assertTrue(um.ok)
        assertTrue(
            EspCompanionProtocol.parseLine("""{"v":1,"t":"rebootAck"}""") is EspMessage.RebootAck
        )
        val baudMsg = EspCompanionProtocol.parseLine(
            """{"v":1,"t":"um980Baud","baud":57600,"ok":true}"""
        )
        assertTrue(baudMsg is EspMessage.Um980Baud)
        assertEquals(57600, (baudMsg as EspMessage.Um980Baud).baud)
        assertTrue(baudMsg.ok)
    }

    @Test
    fun encodeCommands() {
        assertTrue(EspCompanionProtocol.encodeHello().contains("\"t\":\"hello\""))
        assertTrue(EspCompanionProtocol.encodeRelaySet(3).contains("\"mask\":3"))
        assertTrue(EspCompanionProtocol.encodeHello().endsWith("\n"))
    }

    @Test
    fun rejectBadLines() {
        assertNull(EspCompanionProtocol.parseLine(""))
        assertNull(EspCompanionProtocol.parseLine("not-json"))
        val unsupported = EspCompanionProtocol.parseLine("""{"v":2,"t":"hello"}""")
        assertTrue(unsupported is EspMessage.UnsupportedProtocol)
        assertEquals(2, (unsupported as EspMessage.UnsupportedProtocol).version)
        assertNull(EspCompanionProtocol.parseLine("""{"v":1,"t":"unknown"}"""))
    }

    @Test
    fun encodeParseOtaMessages() {
        val begin = EspCompanionProtocol.encodeOtaBegin(12345L, 0xA1B2C3D4L)
        assertTrue(begin.contains("\"t\":\"otaBegin\""))
        assertTrue(begin.contains("\"size\":12345"))
        assertTrue(begin.contains("\"crc32\":"))
        assertTrue(begin.endsWith("\n"))
        assertTrue(EspCompanionProtocol.encodeOtaEnd().contains("\"t\":\"otaEnd\""))

        val ack = EspCompanionProtocol.parseLine(
            """{"v":1,"t":"otaAck","phase":"begin","offset":0,"ok":true}""",
        )
        assertTrue(ack is EspMessage.OtaAck)
        assertEquals("begin", (ack as EspMessage.OtaAck).phase)
        assertTrue(ack.ok)

        val nack = EspCompanionProtocol.parseLine(
            """{"v":1,"t":"otaAck","phase":"chunk","offset":512,"ok":false,"err":"chunk crc"}""",
        ) as EspMessage.OtaAck
        assertFalse(nack.ok)
        assertEquals("chunk crc", nack.err)

        val done = EspCompanionProtocol.parseLine(
            """{"v":1,"t":"otaDone","ok":true}""",
        )
        assertTrue(done is EspMessage.OtaDone)
        assertTrue((done as EspMessage.OtaDone).ok)
    }

    @Test
    fun otaChunkFrameAndCrc() {
        val payload = byteArrayOf(0xE9.toByte(), 0x01, 0x02, 0x03)
        val frame = EspCompanionProtocol.encodeOtaChunkFrame(payload)
        assertEquals(0xA5.toByte(), frame[0])
        assertEquals(0x5A.toByte(), frame[1])
        assertEquals(0, frame[2].toInt() and 0xFF)
        assertEquals(4, frame[3].toInt() and 0xFF)
        assertEquals(payload[0], frame[4])
        val crc = EspCompanionProtocol.crc32Ieee(payload)
        val got = ((frame[8].toLong() and 0xFF) shl 24) or
            ((frame[9].toLong() and 0xFF) shl 16) or
            ((frame[10].toLong() and 0xFF) shl 8) or
            (frame[11].toLong() and 0xFF)
        assertEquals(crc, got)
    }

    @Test
    fun validateFirmwareImageMagic() {
        assertEquals("empty", EspCompanionProtocol.validateFirmwareImage(0, 0xE9))
        assertEquals("too_large", EspCompanionProtocol.validateFirmwareImage(
            EspCompanionProtocol.OTA_MAX_IMAGE_SIZE + 1,
            0xE9,
        ))
        assertEquals("bad_magic", EspCompanionProtocol.validateFirmwareImage(100, 0x00))
        assertNull(EspCompanionProtocol.validateFirmwareImage(100, 0xE9))
    }

    @Test
    fun encodeCanTxAndFilter() {
        val tx = EspCompanionProtocol.encodeCanTx(
            id = 0x280,
            ext = false,
            data = byteArrayOf(0x11, 0x22),
            rtr = false,
        )
        assertTrue(tx.contains("\"t\":\"canTx\""))
        assertTrue(tx.contains("\"id\":\"0x280\""))
        assertTrue(tx.contains("\"ext\":false"))
        assertTrue(tx.contains("\"data\":\"1122\""))
        assertTrue(tx.endsWith("\n"))

        val all = EspCompanionProtocol.encodeCanFilter(acceptAll = true)
        assertTrue(all.contains("\"t\":\"canFilter\""))
        assertTrue(all.contains("\"acceptAll\":true"))

        val filt = EspCompanionProtocol.encodeCanFilter(
            listOf(CanFilterSpec(id = 0x280, mask = 0x7FF, ext = false)),
        )
        assertTrue(filt.contains("\"filters\""))
        assertTrue(filt.contains("0x280"))
        assertTrue(filt.contains("0x7FF"))
        assertTrue(EspCompanionProtocol.encodeCanBaud(500000).contains("\"baud\":500000"))
        assertTrue(EspCompanionProtocol.encodeCanLightBegin().contains("\"t\":\"canLightBegin\""))
        assertTrue(EspCompanionProtocol.encodeCanLightEnd().contains("\"t\":\"canLightEnd\""))
    }

    @Test
    fun parseCanAckAndBaud() {
        val ack = EspCompanionProtocol.parseLine(
            """{"v":1,"t":"canAck","phase":"lightBegin","ok":true}""",
        )
        assertTrue(ack is EspMessage.CanAck)
        assertEquals("lightBegin", (ack as EspMessage.CanAck).phase)
        assertTrue(ack.ok)

        val baud = EspCompanionProtocol.parseLine(
            """{"v":1,"t":"canBaud","baud":250000,"ok":true}""",
        ) as EspMessage.CanBaud
        assertEquals(250000, baud.baud)
        assertTrue(baud.ok)
    }

    @Test
    fun canLightFrameRoundtrip() {
        val frame = CanFrame(
            id = 0x18DAF110,
            ext = true,
            rtr = false,
            data = byteArrayOf(0x02, 0x10.toByte(), 0x03),
            tx = false,
        )
        val payload = EspCompanionProtocol.encodeCanLightFrames(listOf(frame), tx = false)
        assertEquals(EspCompanionProtocol.CAN_LIGHT_FRAME_LEN, payload.size)
        val decoded = EspCompanionProtocol.decodeCanLightPayload(payload)
        assertEquals(1, decoded.size)
        assertEquals(frame.id, decoded[0].id)
        assertTrue(decoded[0].ext)
        assertFalse(decoded[0].rtr)
        assertFalse(decoded[0].tx)
        assertTrue(frame.data.contentEquals(decoded[0].data))
        assertEquals(3, decoded[0].dlc)
    }

    @Test
    fun canLightOtaFrameRoundtrip() {
        val frame = CanFrame(
            id = 0x280,
            ext = false,
            rtr = false,
            data = byteArrayOf(0x01, 0x02, 0x03, 0x04, 0x05, 0x06, 0x07, 0x08),
            tx = true,
        )
        val records = EspCompanionProtocol.encodeCanLightFrames(listOf(frame), tx = true)
        val ota = EspCompanionProtocol.encodeOtaChunkFrame(records)
        val decoder = EspOtaFrameDecoder()
        val payloads = decoder.push(ota)
        assertEquals(1, payloads.size)
        val decoded = EspCompanionProtocol.decodeCanLightPayload(payloads.single())
        assertEquals(1, decoded.size)
        assertEquals(0x280, decoded[0].id)
        assertTrue(decoded[0].tx)
        assertTrue(frame.data.contentEquals(decoded[0].data))
    }

    @Test
    fun otaDecoderHandlesSplitChunks() {
        val records = EspCompanionProtocol.encodeCanLightFrames(
            listOf(CanFrame(id = 0x123, ext = false, data = byteArrayOf(0xAA.toByte()))),
            tx = false,
        )
        val ota = EspCompanionProtocol.encodeOtaChunkFrame(records)
        val decoder = EspOtaFrameDecoder()
        val mid = 6
        assertTrue(decoder.push(ota.copyOfRange(0, mid)).isEmpty())
        val rest = decoder.push(ota.copyOfRange(mid, ota.size))
        assertEquals(1, rest.size)
        val decoded = EspCompanionProtocol.decodeCanLightPayload(rest.single())
        assertEquals(0x123, decoded.single().id)
        assertEquals(1, decoded.single().dlc)
    }

    @Test
    fun parseHexIdAndData() {
        assertEquals(0x280, EspCompanionProtocol.parseHexId("280"))
        assertEquals(0x280, EspCompanionProtocol.parseHexId("0x280"))
        assertEquals(0x18DAF110, EspCompanionProtocol.parseHexId("18DAF110"))
        assertNull(EspCompanionProtocol.parseHexId(""))
        val data = EspCompanionProtocol.parseHexData("11 22:33-44")
        assertNotNull(data)
        assertEquals(4, data!!.size)
        assertEquals(0x11.toByte(), data[0])
        assertEquals(0x44.toByte(), data[3])
        assertTrue(EspCompanionProtocol.parseHexData("")!!.isEmpty())
        assertNull(EspCompanionProtocol.parseHexData("1"))
    }

    @Test
    fun parseHelloBleCaps() {
        val msg = EspCompanionProtocol.parseLine(
            """{"v":1,"t":"hello","fw":"0.8.0","gpioIn":4,"relays":2,"um980":false,"baud":115200,""" +
                """"ble":true,"bleOn":true,"bleMacs":["aa:bb:cc:dd:ee:ff"]}""",
        )
        assertTrue(msg is EspMessage.Hello)
        val hello = msg as EspMessage.Hello
        assertTrue(hello.ble)
        assertTrue(hello.bleOn)
        assertEquals(listOf("aa:bb:cc:dd:ee:ff"), hello.bleMacs)
    }

    @Test
    fun parseAndEncodeBleMessages() {
        val btn = EspCompanionProtocol.parseLine(
            """{"v":1,"t":"bleBtn","mac":"AA:BB:CC:DD:EE:FF","btn":2,"act":"double",""" +
                """"bat":87,"rssi":-62,"ms":1001}""",
        ) as EspMessage.BleBtn
        assertEquals("aa:bb:cc:dd:ee:ff", btn.mac)
        assertEquals(2, btn.btn)
        assertEquals("double", btn.act)
        assertEquals(87, btn.bat)
        assertEquals(-62, btn.rssi)

        val status = EspCompanionProtocol.parseLine(
            """{"v":1,"t":"bleStatus","on":true,"learn":false,"macs":["11:22:33:44:55:66"],""" +
                """"lastBat":50,"lastRssi":-70,"lastMac":"11:22:33:44:55:66"}""",
        ) as EspMessage.BleStatus
        assertTrue(status.on)
        assertFalse(status.learn)
        assertEquals(listOf("11:22:33:44:55:66"), status.macs)
        assertEquals(50, status.lastBat)
        assertEquals("11:22:33:44:55:66", status.lastMac)
        assertTrue(status.hasOn)
        assertTrue(status.hasMacs)
        assertFalse(status.hasPhones)
        assertFalse(status.hasRelays)

        val phonesChunk = EspCompanionProtocol.parseLine(
            """{"v":1,"t":"bleStatus","phones":[{"id":"c3aa1f4d","name":"Redmi"}]}""",
        ) as EspMessage.BleStatus
        assertTrue(phonesChunk.hasPhones)
        assertFalse(phonesChunk.hasMacs)
        assertFalse(phonesChunk.hasOn)
        assertEquals("c3aa1f4d", phonesChunk.phones[0].id)

        val relaysChunk = EspCompanionProtocol.parseLine(
            """{"v":1,"t":"bleStatus","relays":[{"id":"cede0b7a","name":"Gate","online":true,"mask":1}]}""",
        ) as EspMessage.BleStatus
        assertTrue(relaysChunk.hasRelays)
        assertFalse(relaysChunk.hasPhones)
        assertEquals("cede0b7a", relaysChunk.relays[0].id)

        val set = EspCompanionProtocol.encodeBleSet(true)
        assertTrue(set.contains("\"t\":\"bleSet\""))
        assertTrue(set.contains("\"on\":true"))
        val learn = EspCompanionProtocol.encodeBleLearnBegin(15_000L)
        assertTrue(learn.contains("bleLearnBegin"))
        assertTrue(learn.contains("15000"))
        val forget = EspCompanionProtocol.encodeBleForgetAll()
        assertTrue(forget.contains("\"all\":true"))
    }

    @Test
    fun bleKeyMessages() {
        val hello = EspCompanionProtocol.parseLine(
            """{"v":1,"t":"hello","fw":"0.11.0","ble":true,"bleOn":true,"bleMacs":[],"bleKey":true}""",
        ) as EspMessage.Hello
        assertTrue(hello.bleKey)
        val oldHello = EspCompanionProtocol.parseLine(
            """{"v":1,"t":"hello","fw":"0.10.5","ble":true}""",
        ) as EspMessage.Hello
        assertFalse(oldHello.bleKey)
        assertFalse(oldHello.relayHello)
        val relayHello = EspCompanionProtocol.parseLine(
            """{"v":1,"t":"hello","fw":"0.14.1","relayHello":true}""",
        ) as EspMessage.Hello
        assertTrue(relayHello.relayHello)

        val status = EspCompanionProtocol.parseLine(
            """{"v":1,"t":"bleStatus","on":true,"learn":false,""" +
                """"macs":["11:22:33:44:55:66","aa:bb:cc:dd:ee:ff"],"keyed":["AA:BB:CC:DD:EE:FF"]}""",
        ) as EspMessage.BleStatus
        assertEquals(listOf("aa:bb:cc:dd:ee:ff"), status.keyed)

        val key = "231d39c1d7cc1ab1aee224cd096db932"
        val learn = JSONObject(EspCompanionProtocol.encodeBleLearnBegin(20_000L, key))
        assertEquals("bleLearnBegin", learn.getString("t"))
        assertEquals(key, learn.getString("key"))
        assertFalse(JSONObject(EspCompanionProtocol.encodeBleLearnBegin(20_000L)).has("key"))

        val set = JSONObject(EspCompanionProtocol.encodeBleKey("AA:BB:CC:DD:EE:FF", key))
        assertEquals("bleKey", set.getString("t"))
        assertEquals("aa:bb:cc:dd:ee:ff", set.getString("mac"))
        assertEquals(key, set.getString("key"))
        assertEquals("", JSONObject(EspCompanionProtocol.encodeBleKey("aa:bb:cc:dd:ee:ff", "")).getString("key"))
    }

    @Test
    fun normalizeBleKey() {
        val key = "231d39c1d7cc1ab1aee224cd096db932"
        assertEquals(key, EspCompanionProtocol.normalizeBleKey(key))
        assertEquals(key, EspCompanionProtocol.normalizeBleKey(" 231D39C1D7CC1AB1AEE224CD096DB932 "))
        assertEquals(key, EspCompanionProtocol.normalizeBleKey("23:1d:39:c1:d7:cc:1a:b1:ae:e2:24:cd:09:6d:b9:32"))
        assertEquals(key, EspCompanionProtocol.normalizeBleKey("231d 39c1 d7cc 1ab1 aee2 24cd 096d b932"))
        assertEquals("", EspCompanionProtocol.normalizeBleKey("   "))
        assertNull(EspCompanionProtocol.normalizeBleKey("231d39c1d7cc1ab1aee224cd096db9"))
        assertNull(EspCompanionProtocol.normalizeBleKey("231d39c1d7cc1ab1aee224cd096db93g"))
        assertNull(EspCompanionProtocol.normalizeBleKey("2 31d39c1d7cc1ab1aee224cd096db932"))
    }

    @Test
    fun parseApStatusAndEncodeApCfg() {
        val status = EspCompanionProtocol.parseLine(
            """{"v":1,"t":"apStatus","on":true,"sta":true,"ssid":"TBox","psk":"tbox8765",""" +
                """"ip":"192.168.4.1","freq":2462,"ch":11,"huIp":"192.168.42.1","panel":8765}""",
        ) as EspMessage.ApStatus
        assertTrue(status.on)
        assertTrue(status.sta)
        assertEquals("TBox", status.ssid)
        assertEquals("tbox8765", status.password)
        assertEquals(2462, status.freqMhz)
        assertEquals("192.168.42.1", status.huIp)
        val cfg = EspCompanionProtocol.encodeApCfg(true, "hu", "abcd1234", 9000, "TBox-ab12", "cabin8765")
        assertTrue(cfg.contains("\"t\":\"apCfg\""))
        assertTrue(cfg.contains("\"huSsid\":\"hu\""))
        assertTrue(cfg.contains("\"huPsk\":\"abcd1234\""))
        assertTrue(cfg.contains("\"port\":9000"))
        assertTrue(cfg.contains("\"apSsid\":\"TBox-ab12\""))
        assertTrue(cfg.contains("\"apPsk\":\"cabin8765\""))
    }

    @Test
    fun parsePhoneCompanionUsb() {
        val pair = EspCompanionProtocol.parseLine(
            """{"v":1,"t":"phonePair","id":"0a1b2c3d","name":"Телефон"}""",
        ) as EspMessage.PhonePair
        assertEquals("0a1b2c3d", pair.id)
        assertEquals("Телефон", pair.name)
        val cmd = EspCompanionProtocol.parseLine(
            """{"v":1,"t":"phoneCmd","id":"0a1b2c3d","op":1,"seat":0,"arg":230}""",
        ) as EspMessage.PhoneCmd
        assertEquals(1, cmd.op)
        assertEquals(230, cmd.arg)
        assertTrue(EspCompanionProtocol.parseLine("""{"v":1,"t":"phoneSnapReq"}""") is EspMessage.PhoneSnapReq)
        val status = EspCompanionProtocol.parseLine(
            """{"v":1,"t":"bleStatus","on":true,"learn":false,"phoneLearn":true,"macs":[],""" +
                """"phones":[{"id":"0a1b2c3d","name":"Телефон"}]}""",
        ) as EspMessage.BleStatus
        assertTrue(status.phoneLearn)
        assertEquals("Телефон", status.phones.single().name)
        val allow = EspCompanionProtocol.encodePhoneAllow("0A1B2C3D")
        assertTrue(allow.contains("\"id\":\"0a1b2c3d\""))
        assertFalse(allow.contains("key"))
    }

    private fun parseReceived(line: String): EspMessage? =
        EspCompanionProtocol.parseLine(EspCompanionProtocol.extractMessageJson(line))

    @Test
    fun receivedBleStatusKeepsNestedPhones() {
        val status = parseReceived(
            """{"v":1,"t":"bleStatus","on":true,"learn":false,"phoneLearn":true,"macs":[],""" +
                """"phones":[{"id":"0a1b2c3d","name":"Pixel"},{"id":"11223344","name":"A"}],"lastBat":-1,"lastRssi":0}""",
        ) as EspMessage.BleStatus
        assertTrue(status.phoneLearn)
        assertEquals(listOf("0a1b2c3d", "11223344"), status.phones.map { it.id })
    }

    @Test
    fun receivedLineCutByOldFirmwareYieldsTheGluedMessage() {
        val msg = parseReceived(
            """{"v":1,"t":"hello","fw":"0.10.2","gpioIn":8,"rel""" +
                """{"v":1,"t":"bleStatus","on":true,"learn":false,"phoneLearn":false,"macs":[],"phones":[]}""",
        )
        assertTrue(msg is EspMessage.BleStatus)
    }

    @Test
    fun receivedOtaAckIsCutOutOfBinaryJunk() {
        val msg = parseReceived("\u0000\u00a5Z{\"v\":1,\"t\":\"otaAck\",\"phase\":\"begin\",\"ok\":true}\u0001\u0002")
        assertNotNull(msg)
        assertTrue(msg is EspMessage.OtaAck)
    }

    @Test
    fun relayPulseAndOtaMagicStayDistinctFromBridge() {
        val pulse = EspCompanionProtocol.encodeRelayPulse(1, 300)
        assertTrue(pulse.contains("\"ch\":1"))
        assertTrue(pulse.contains("\"pulseMs\":300"))
        val payload = byteArrayOf(0xE9.toByte(), 0x01)
        val ota = EspCompanionProtocol.encodeOtaChunkFrame(payload, otaFraming = true)
        val bridge = EspCompanionProtocol.encodeBridgeChunkFrame(payload)
        assertEquals(0x5B.toByte(), ota[1])
        assertEquals(0x5A.toByte(), bridge[1])
    }

    @Test
    fun phonesSkipRelayRecordsAndPairCarriesKind() {
        val status = EspCompanionProtocol.parseLine(
            """{"v":1,"t":"bleStatus","on":true,"phones":[""" +
                """{"id":"0a1b2c3d","name":"Pixel"},{"id":"aabbccdd","name":"Board","r":1}],""" +
                """"relays":[{"id":"aabbccdd","name":"Board"}]}""",
        ) as EspMessage.BleStatus
        assertEquals(listOf("0a1b2c3d"), status.phones.map { it.id })
        assertEquals("aabbccdd", status.relays.single().id)
        val pair = EspCompanionProtocol.parseLine(
            """{"v":1,"t":"phonePair","id":"aabbccdd","name":"Board","kind":"relay","rssi":-40}""",
        ) as EspMessage.PhonePair
        assertEquals("relay", pair.kind)
        assertEquals(-40, pair.rssi)
    }

    @Test
    fun redactSecretsKeepsTheRestOfTheLine() {
        val raw = """{"t":"apCfg","huPsk":"abcd1234","apPsk":"cabin","psk":"x"}"""
        val safe = EspCompanionProtocol.redactSecrets(raw)
        assertFalse(safe.contains("abcd1234"))
        assertFalse(safe.contains("cabin"))
        assertTrue(safe.contains("\"huPsk\":\"***\""))
        assertTrue(safe.contains("\"t\":\"apCfg\""))
    }

    @Test
    fun relayEchoKeepsLatchedApartFromTheDrivenMask() {
        val msg = EspCompanionProtocol.parseLine(
            """{"v":1,"t":"relay","mask":3,"latched":2,"pulse":1}""",
        ) as EspMessage.Relay
        assertEquals(3, msg.mask)
        assertEquals(2, msg.latched)
        assertEquals(1, msg.pulse)
        val old = EspCompanionProtocol.parseLine("""{"v":1,"t":"relay","mask":1}""") as EspMessage.Relay
        assertEquals(null, old.latched)
    }

    @Test
    fun relayDevSetCarriesReqAndAckEchoesIt() {
        val line = EspCompanionProtocol.encodeRelayDevSet("aabbccdd", 1, 0, req = 7)
        assertTrue(line.contains("\"req\":7"))
        val ack = EspCompanionProtocol.parseLine(
            """{"v":1,"t":"bleAck","phase":"relayDevSet","ok":true,"err":"queued","req":7}""",
        ) as EspMessage.BleAck
        assertEquals(7, ack.req)
        val legacy = EspCompanionProtocol.parseLine(
            """{"v":1,"t":"bleAck","phase":"relayDevSet","ok":true,"err":"queued"}""",
        ) as EspMessage.BleAck
        assertEquals(null, legacy.req)
    }

    @Test
    fun firmwareCompareGatesPulseAndBlindOta() {
        assertTrue(EspCompanionProtocol.firmwareAtLeast("0.14.0", 0, 14, 0))
        assertFalse(EspCompanionProtocol.firmwareAtLeast("0.13.2", 0, 14, 0))
        assertTrue(EspCompanionProtocol.firmwareAtLeast("v0.13.2-dev", 0, 13, 2))
        assertTrue(EspCompanionProtocol.firmwareAllowsBlindOta("0.8.1"))
        assertFalse(EspCompanionProtocol.firmwareAllowsBlindOta("0.9.0"))
        assertFalse(EspCompanionProtocol.firmwareAllowsBlindOta(""))
    }
}
