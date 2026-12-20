package vad.dashing.tbox.obd

/**
 * Pure ELM327 / OBD-II text protocol helpers (no I/O).
 */
object Elm327Protocol {
    val INIT_COMMANDS: List<String> = listOf(
        "ATZ",
        "ATE0",
        "ATL0",
        "ATS0",
        "ATH0",
        "ATSP0",
    )

    /**
     * ELM327 default timeout after [INIT_COMMANDS] (`ATZ`): `0x32` × 4 ms = 200 ms.
     * Init does not send `ATST`; restore after Jetour UDS returns to this value.
     */
    const val INIT_ST_HEX = "32"

    /** Jetour UDS timeout: `ATST64` ≈ 400 ms (`0x64` × 4 ms), as in the Jetour profile. */
    const val JETOUR_UDS_ST_HEX = "64"

    const val INIT_TIMEOUT_COMMAND = "ATST32"
    const val JETOUR_UDS_TIMEOUT_COMMAND = "ATST64"

    /**
     * Adapter state after selective Jetour UDS / IHU config: drop the CRA filter
     * (`ATAR`; this clone rejects bare `ATCRA`), auto flow-control, functional
     * header, auto protocol, and the init-profile timeout.
     */
    val RESTORE_OBD_ADAPTER_COMMANDS: List<String> = listOf(
        "ATAR",
        "ATFC SM 0",
        "ATSH 7DF",
        "ATSP0",
        INIT_TIMEOUT_COMMAND,
    )

    const val ADAPTER_VOLTAGE_REQUEST = "ATRV"
    const val STORED_DTC_REQUEST = "03"
    const val PENDING_DTC_REQUEST = "07"
    const val PERMANENT_DTC_REQUEST = "0A"
    const val CLEAR_DTC_REQUEST = "04"
    const val PROTOCOL_DESC_REQUEST = "ATDP"
    const val PROTOCOL_NUM_REQUEST = "ATDPN"
    /** Mode 09: VIN (vehicle identification number). */
    const val VIN_REQUEST = "0902"
    /** Mode 02 PID that returns the DTC which triggered the freeze frame. */
    const val FREEZE_FRAME_DTC_PID = 0x02

    fun mode01Request(pid: Int): String =
        "01" + "%02X".format(pid and 0xFF)

    /** Mode 02 freeze-frame request for [pid], frame 0 (`02 PID 00`). */
    fun mode02Request(pid: Int): String =
        "02" + "%02X".format(pid and 0xFF) + "00"

    /** Two-byte Mode 02 form for ECUs that reject the frame byte. */
    fun mode02LegacyRequest(pid: Int): String =
        "02" + "%02X".format(pid and 0xFF)

    /**
     * First service byte of a non-AT terminal command that can clear codes,
     * reset a module, or write ECU data.
     */
    fun isDangerousTerminalCommand(command: String): Boolean {
        val trimmed = command.trim()
        if (trimmed.isEmpty() || trimmed.startsWith("AT", ignoreCase = true)) return false
        val compact = trimmed.replace(" ", "").uppercase()
        if (compact.length < 2) return false
        if (compact.any { it !in '0'..'9' && it !in 'A'..'F' }) return false
        val service = compact.substring(0, 2).toIntOrNull(16) ?: return false
        return service in DANGEROUS_TERMINAL_SERVICES
    }

    /** Retry [mode02LegacyRequest] when the frame-0 request got NO DATA or a `7F` NRC. */
    fun mode02ShouldRetryLegacy(raw: String): Boolean {
        if (normalizeResponse(raw).uppercase().contains("NO DATA")) return true
        return assembleObdResponseFrames(raw).any { frame -> frame.size >= 3 && frame[0] == 0x7F }
    }

    fun mode09Request(pid: Int): String =
        "09" + "%02X".format(pid and 0xFF)

    /**
     * True when the ELM response indicates a failed command / bus fault.
     *
     * Successful bus bring-up (`BUS INIT: OK`) is **not** an error — common during ATSP0.
     */
    fun isElmError(response: String): Boolean {
        val normalized = normalizeResponse(response)
        if (normalized.isBlank()) return false
        // Strip successful init chatter before classifying.
        val u = normalized
            .uppercase()
            .replace(Regex("""BUS\s*INIT\s*:\s*OK"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
        if (u.isEmpty()) return false
        if (u.contains("UNABLE TO CONNECT")) return true
        if (u.contains("CAN ERROR")) return true
        if (u.contains("BUFFER FULL")) return true
        if (u.contains("STOPPED")) return true
        if (u.contains("NO DATA")) return true
        // Failed bus init (ERROR / ERROR…) — not the stripped OK form.
        if (u.contains("BUS INIT")) return true
        if (u.contains("ERROR")) return true
        // Lone '?' is ELM unknown-command; ignore '?' inside longer hex/noise after strip.
        if (u == "?" || u.endsWith(" ?") || u.startsWith("? ")) return true
        if (Regex("""(?<![0-9A-F])\?(?![0-9A-F])""").containsMatchIn(u)) return true
        return false
    }

    /**
     * AT setup command succeeded: the adapter returned a non-blank reply that is
     * not an ELM error. A `>`-only / empty reply is not success — [isElmError]
     * treats blank as non-error, so clones that ignore `ATST64` would otherwise
     * look like a completed Jetour UDS setup.
     */
    fun isAtCommandOk(response: String): Boolean {
        if (normalizeResponse(response).isBlank()) return false
        return !isElmError(response)
    }

    /**
     * Jetour UDS poll may proceed only when `ATSP6` is accepted and the required
     * `ATST64` reply is checked. Failed or silent `ATST64` must not count as setup.
     */
    fun jetourUdsAdapterSetupOk(atsp6Reply: String, atst64Reply: String): Boolean =
        !isElmError(atsp6Reply) && isAtCommandOk(atst64Reply)

    /**
     * True when [Elm327BluetoothSession.transact] ended without the ELM `>` prompt:
     * either no bytes at all within the window, or the full window elapsed (partial
     * data without a prompt). Indicates a silently dead / degraded RFCOMM link.
     */
    fun isSilentTimeout(raw: String, elapsedMs: Long, timeoutMs: Long): Boolean =
        raw.isBlank() || elapsedMs >= timeoutMs

    fun normalizeResponse(raw: String): String =
        raw
            .replace(">", "")
            .replace("SEARCHING...", "", ignoreCase = true)
            .replace(Regex("""(?i)BUS\s*INIT\s*:\s*(?:\.{3}\s*)?OK"""), "")
            .replace("\r", " ")
            .replace("\n", " ")
            .trim()

    /**
     * Compact UDS negative response `7FSIDNRC` (e.g. `7F2222`) when [raw] carries
     * one, else null. Accepts spaced/`0:`-prefixed clone forms. Callers can pass
     * the string straight to UI error mapping (`7F..22` → conditions not correct).
     */
    fun formatUdsNegativeResponseCode(raw: String): String? {
        val compact = raw.uppercase()
            .replace(Regex("""[^0-9A-F]"""), "")
        // Prefer SID 0x22 (RDBI) when several 7F blobs appear; otherwise first hit.
        val matches = Regex("""7F([0-9A-F]{2})([0-9A-F]{2})""").findAll(compact).toList()
        if (matches.isEmpty()) return null
        val preferred = matches.firstOrNull { it.groupValues[1] == "22" } ?: matches.first()
        return "7F" + preferred.groupValues[1] + preferred.groupValues[2]
    }

    /**
     * OBD payload bytes with ELM CAN framing removed.
     *
     * Drops a standalone length-marker line (`014`, `00A`) after using it to
     * cut the following indexed group (ISO 15765 padding is not payload),
     * takes `N:` index lines in index order (spaced or `N:AABB`), strips ATH1
     * PCI (`7E8 10` / `7E8 21`) and cuts that group to the First Frame length,
     * and keeps plain single-frame lines. Separate single-frame lines stay
     * separate until [assembleObdPayloadBytes] concatenates them. Status words
     * (`NO DATA`, `SEARCHING...`, `BUS INIT: ...OK`) contribute no nibbles.
     */
    fun assembleObdPayloadBytes(raw: String): List<Int> =
        assembleObdResponseFrames(raw).flatten()

    /** One list per ECU reply. Indexed / ATH1 multi-frame lines are one reply. */
    fun assembleObdResponseFrames(raw: String): List<List<Int>> {
        val frames = mutableListOf<List<Int>>()
        val indexed = mutableListOf<IndexedObdLine>()
        val athPayload = mutableListOf<Int>()
        var athOpen = false
        var pendingIndexedLength: Int? = null
        var athLimit: Int? = null

        fun flushIndexed() {
            if (indexed.isEmpty()) return
            var bytes = indexed.sortedBy { it.index }.flatMap { it.data }
            val limit = pendingIndexedLength
            pendingIndexedLength = null
            if (limit != null && bytes.size > limit) bytes = bytes.take(limit)
            indexed.clear()
            if (bytes.isNotEmpty()) frames += bytes
        }

        fun flushAth() {
            if (!athOpen) return
            var bytes = athPayload.toList()
            val limit = athLimit
            if (limit != null && bytes.size > limit) bytes = bytes.take(limit)
            athPayload.clear()
            athOpen = false
            athLimit = null
            if (bytes.isNotEmpty()) frames += bytes
        }

        for (rawLine in raw.split('\r', '\n')) {
            val line = cleanObdLine(rawLine)
            if (line.isEmpty()) continue
            if (LENGTH_MARKER.matches(line)) {
                flushIndexed()
                flushAth()
                pendingIndexedLength = line.toIntOrNull(16)
                continue
            }
            val indexedLine = parseIndexedObdLine(line)
            if (indexedLine != null) {
                flushAth()
                if (indexedLine.index == 0 && indexed.isNotEmpty()) flushIndexed()
                indexed += indexedLine
                continue
            }
            val athLine = parseAthObdLine(line)
            if (athLine != null) {
                flushIndexed()
                when (athLine.pci and 0xF0) {
                    0x10 -> {
                        flushAth()
                        athPayload += athLine.data
                        athLimit = athLine.declaredLength
                        athOpen = true
                    }
                    0x20 -> {
                        athPayload += athLine.data
                        athOpen = true
                    }
                    else -> {
                        flushAth()
                        if (athLine.data.isNotEmpty()) frames += athLine.data
                    }
                }
                continue
            }
            val plain = parsePlainHexLine(line)
            if (plain != null) {
                flushIndexed()
                flushAth()
                if (plain.isNotEmpty()) frames += plain
            }
        }
        flushIndexed()
        flushAth()
        return frames
    }

    /** Human-readable ATDP / ATDPN payload (strip echo/noise). */
    fun parseAtTextResponse(raw: String): String? {
        val n = normalizeResponse(raw)
        if (n.isBlank() || isElmError(raw)) return null
        return n
            .replace(Regex("""(?i)^ATDPN?\s*"""), "")
            .trim()
            .takeIf { it.isNotEmpty() }
    }

    fun extractHexBytes(raw: String): List<Int> {
        val cleaned = normalizeResponse(raw)
            .uppercase()
            .replace(" ", "")
            .filter { it in '0'..'9' || it in 'A'..'F' }
        if (cleaned.length < 2) return emptyList()
        val even = if (cleaned.length % 2 == 0) cleaned else cleaned.dropLast(1)
        return even.chunked(2).mapNotNull { pair -> pair.toIntOrNull(16) }
    }

    /**
     * Parse an ELM327 multiframe ISO-TP response into UDS payload bytes.
     *
 * Accepted textual shapes (ELM v1.4, `ATS0`, headers off — the app default):
 *  - `026`-style standalone total-length marker line (skipped);
 *  - `0: …` / `1: …` indexed lines where the payload bytes follow directly
 *    (FF on line 0, CF on lines 1+ — no PCI bytes in the data); the clone
 *    prints the same shape with no spaces after the index (`0:62DEAD…`);
     *  - plain `62 DE AD …` single-frame line;
     * and with `ATH1`: `7EA 10 …` / `7EA 21 …` lines — CAN ID, then PCI (SF/FF/CF)
     * and data. CF sequence numbers are ignored (arrival-order concatenation).
     *
     * Returns null when nothing recognizable is present (NO DATA, prompts,
     * negative `7F` response, flow-control frames).
     */
    fun parseIsoTpMultiframe(raw: String): List<Int>? {
        val lines = raw.uppercase()
            .split('\n')
            .map { it.replace('\r', ' ').trim() }
            .filter { it.isNotEmpty() }
        // Parse each line into (pci: Int?, data: List<Int>) — pci is null when the
        // line shape carries no PCI (ATS0 indexed / marker-free payload lines).
        data class Line(val pci: Int?, val data: List<Int>)
        val lines2 = mutableListOf<Line>()
        for (line in lines) {
            // Standalone total-length marker (`026` = 38 bytes) some clones print.
            if (Regex("^\\d{3}$").matches(line)) continue
            // Some clones glue the length marker onto the first indexed line:
            // `023 0:62D009FFFFFFF` (live D0 09 dump). Peel the marker and keep
            // the indexed payload — otherwise the ATH1 branch misreads `023` as
            // a CAN ID and drops the line → unexpected_response.
            val gluedMarker = Regex("^([0-9A-F]{3})\\s+([0-9A-F]:.+)$").find(line)
            val effectiveLine = if (gluedMarker != null) gluedMarker.groupValues[2] else line
            // `0:62DEAD…` / `1:0000…` — indexed lines without spaces after the
            // index (real clone shape); same payload-only semantics as spaced form.
            val nospace = Regex("^([0-9A-F]):(.+)$").find(effectiveLine)
            if (nospace != null) {
                val data = nospace.groupValues[2]
                    .replace(" ", "")
                    .chunked(2)
                    .mapNotNull { pair -> pair.takeIf { it.length == 2 }?.toIntOrNull(16) }
                    .filter { it != null }
                    .map { it!! }
                if (data.isNotEmpty()) lines2 += Line(null, data)
                continue
            }
            val tokens = effectiveLine.split(" ", "\t").filter { it.isNotEmpty() }
            if (tokens.isEmpty()) continue
            val first = tokens.first()
            if (first.length == 2 && first.endsWith(":") && first[0] in '0'..'F') {
                // `0: 62 DE AD …` — payload bytes only, no PCI.
                val data = tokens.drop(1)
                    .mapNotNull { tok -> tok.takeIf { it.length == 2 }?.toIntOrNull(16) }
                    .filter { it != null }
                    .map { it!! }
                if (data.isNotEmpty()) lines2 += Line(null, data)
                continue
            }
            if (first.length == 3 && first.all { it in '0'..'9' || it in 'A'..'F' } && tokens.size >= 2) {
                // ATH1 form: `7EA 10 …` / `7EA 21 …` — CAN ID + PCI + data.
                val pciTok = tokens[1]
                val pci = if (pciTok.length == 2) pciTok.toIntOrNull(16) else null
                val data = tokens.drop(2)
                    .mapNotNull { tok -> tok.takeIf { it.length == 2 }?.toIntOrNull(16) }
                    .filter { it != null }
                    .map { it!! }
                if (pci != null) {
                    // First Frame carries the total length byte right after the PCI.
                    val payloadData = if (pci.and(0xF0) == 0x10 && data.isNotEmpty()) data.drop(1) else data
                    lines2 += Line(pci, payloadData)
                    continue
                }
            }
            // Fallback: spaced (`62 DE AD …`) or ATS0 compact (`62010A0B1C`).
            // Token length==2 only misses compact single-frame Jetour/ECM replies
            // (init uses ATS0; CarScanner ATH1 avoids this shape).
            val plain = parsePlainHexLine(effectiveLine) ?: continue
            if (plain.isEmpty()) continue
            val data = stripLeadingIsoTpSingleFramePci(plain)
            if (data.isNotEmpty()) lines2 += Line(null, data)
        }
        if (lines2.isEmpty()) return null
        // UDS negative response (7F SID NRC) — not config payload.
        if (lines2.any { it.pci == null && it.data.firstOrNull() == 0x7F }) return null
        val payload = mutableListOf<Int>()
        var expectingCf = false
        for (l in lines2) {
            val pci = l.pci
            if (pci == null) {
                // ATS0 indexed/marker-free shape: line 0 already has FF/SF stripped by
                // the adapter, so everything is payload.
                payload += l.data
                continue
            }
            when (pci.and(0xF0)) {
                0x00 -> {
                    payload += l.data
                    expectingCf = false
                }
                0x10 -> {
                    payload += l.data
                    expectingCf = true
                }
                0x20 -> {
                    payload += l.data
                }
                0x30 -> {
                    // Flow control from us echoed back — stop.
                    if (expectingCf) return null
                }
            }
        }
        return payload.takeIf { it.isNotEmpty() }
    }

    fun parseMode01DataBytes(raw: String, pid: Int): ByteArray? {
        if (isElmError(raw) && !normalizeResponse(raw).uppercase().contains("41")) {
            return null
        }
        val bytes = assembleObdPayloadBytes(raw)
        if (bytes.isEmpty()) return null
        val wantPid = pid and 0xFF
        var i = 0
        while (i + 1 < bytes.size) {
            if (bytes[i] == 0x41 && bytes[i + 1] == wantPid) {
                return bytes.drop(i + 2).map { it.toByte() }.toByteArray()
            }
            i++
        }
        return null
    }

    /**
     * Mode 02 payload after `42 XX [frame]`.
     * SAE includes a freeze-frame number byte (usually `00`); it is always stripped.
     */
    fun parseMode02DataBytes(raw: String, pid: Int): ByteArray? {
        if (isElmError(raw) && !normalizeResponse(raw).uppercase().contains("42")) {
            return null
        }
        val bytes = assembleObdPayloadBytes(raw)
        if (bytes.isEmpty()) return null
        val wantPid = pid and 0xFF
        var i = 0
        while (i + 1 < bytes.size) {
            if (bytes[i] == 0x42 && bytes[i + 1] == wantPid) {
                val afterPid = bytes.drop(i + 2)
                // SAE: 42 PID FRAME DATA… — drop FRAME when present.
                val payload = if (afterPid.isNotEmpty()) afterPid.drop(1) else afterPid
                return payload.map { it.toByte() }.toByteArray()
            }
            i++
        }
        return null
    }

    /** DTC that caused freeze frame (Mode 02 PID `0x02`). */
    fun parseFreezeFrameDtc(raw: String): Result<ObdDtc?> {
        val normalized = normalizeResponse(raw)
        if (normalized.isBlank()) {
            return Result.failure(IllegalStateException("empty"))
        }
        val upper = normalized.uppercase()
        if (upper.contains("NO DATA")) {
            return Result.success(null)
        }
        if (isElmError(raw) && !upper.contains("42")) {
            return Result.failure(IllegalStateException(normalized.take(80)))
        }
        val data = parseMode02DataBytes(raw, FREEZE_FRAME_DTC_PID)
            ?: return Result.failure(IllegalStateException("no_ff_dtc"))
        if (data.size < 2) {
            return Result.success(null)
        }
        return Result.success(
            ObdDtc.fromBytes(data[0].toInt() and 0xFF, data[1].toInt() and 0xFF),
        )
    }

    /**
     * Mode 02 support bitfield (`0200` / `0220`…) — same layout as Mode 01, response `42`.
     * Every ECU frame is OR-ed, same as [parsePidSupportBitfield].
     */
    fun parseMode02PidSupportBitfield(raw: String, bitfieldPid: Int): Result<PidSupportBitfield> =
        parseSupportBitfield(raw, bitfieldPid, service = 0x42)

    fun decodeMode01Pid(pid: Int, data: ByteArray): Double? {
        if (data.isEmpty()) return null
        fun u(i: Int): Int? = data.getOrNull(i)?.toInt()?.and(0xFF)
        val a = u(0) ?: return null
        val b = u(1)
        return when (pid and 0xFF) {
            0x04 -> a * 100.0 / 255.0
            0x05 -> a - 40.0
            0x06, 0x07, 0x08, 0x09 -> (a - 128.0) * 100.0 / 128.0
            0x0A -> a * 3.0
            0x0B -> a.toDouble()
            0x0C -> {
                val bb = b ?: return null
                ((a * 256) + bb) / 4.0
            }
            0x0D -> a.toDouble()
            0x0E -> a / 2.0 - 64.0
            0x0F -> a - 40.0
            0x10 -> {
                val bb = b ?: return null
                ((a * 256) + bb) / 100.0
            }
            0x11 -> a * 100.0 / 255.0
            0x14, 0x15, 0x16, 0x17, 0x18, 0x19, 0x1A, 0x1B -> a / 200.0
            0x1F -> {
                val bb = b ?: return null
                ((a * 256) + bb).toDouble()
            }
            0x21 -> {
                val bb = b ?: return null
                ((a * 256) + bb).toDouble()
            }
            0x22 -> {
                val bb = b ?: return null
                ((a * 256) + bb) * 0.079
            }
            0x23, 0x59 -> {
                val bb = b ?: return null
                ((a * 256) + bb) * 10.0
            }
            0x2C, 0x2E, 0x2F, 0x45, 0x47, 0x48, 0x49, 0x4A, 0x4B, 0x4C, 0x5A ->
                a * 100.0 / 255.0
            0x2D -> (a - 128.0) * 100.0 / 128.0
            0x31 -> {
                val bb = b ?: return null
                ((a * 256) + bb).toDouble()
            }
            0x33 -> a.toDouble()
            0x3C, 0x3D, 0x3E, 0x3F -> {
                val bb = b ?: return null
                ((a * 256) + bb) / 10.0 - 40.0
            }
            0x42 -> {
                val bb = b ?: return null
                ((a * 256) + bb) / 1000.0
            }
            0x43 -> {
                val bb = b ?: return null
                ((a * 256) + bb) * 100.0 / 255.0
            }
            0x44 -> {
                val bb = b ?: return null
                ((a * 256) + bb) / 32768.0
            }
            0x46, 0x5C -> a - 40.0
            0x52 -> a * 100.0 / 255.0
            0x5B -> a * 100.0 / 255.0
            0x5E -> {
                val bb = b ?: return null
                ((a * 256) + bb) / 20.0
            }
            else -> null
        }
    }

    fun parseAdapterVoltage(raw: String): Double? {
        val n = normalizeResponse(raw).uppercase().replace("V", "").trim()
        if (isElmError(raw) && !n.any { it.isDigit() }) return null
        val match = Regex("""(\d+(?:\.\d+)?)""").find(n) ?: return null
        return match.groupValues[1].toDoubleOrNull()
    }

    fun parseAdapterVersion(initResponse: String): String? {
        val match = Regex("""(?i)ELM327[ \t]*v?[0-9][^\r\n>]*""").find(initResponse) ?: return null
        return match.value.trim().takeIf { it.isNotEmpty() }
    }

    /** True when an ATZ/ATI banner identifies the peer as an ELM327. */
    fun looksLikeElm327(raw: String): Boolean =
        raw.contains("ELM327", ignoreCase = true)

    /**
     * Result of one Mode 01 PID-support bitfield (`0100`, `0120`, …).
     *
     * [supportedPids] are live-data PID bytes in this 32-slot window (excludes the
     * next-bitfield marker PID itself, e.g. `0x20` / `0x40`).
     * [nextBitfieldPid] is set when the ECU reports another support page.
     */
    data class PidSupportBitfield(
        val supportedPids: Set<Int>,
        val nextBitfieldPid: Int?,
    )

    /**
     * Parse `41 xx` support bitfield for [bitfieldPid] (`0x00`, `0x20`, …).
     * Bit A7 → [bitfieldPid]+1, …, bit D0 → [bitfieldPid]+0x20 (next page flag).
     * Each ECU line is its own frame; the 4 data bytes are OR-ed.
     */
    fun parsePidSupportBitfield(raw: String, bitfieldPid: Int): Result<PidSupportBitfield> =
        parseSupportBitfield(raw, bitfieldPid, service = 0x41)

    private fun parseSupportBitfield(
        raw: String,
        bitfieldPid: Int,
        service: Int,
    ): Result<PidSupportBitfield> {
        val base = bitfieldPid and 0xFF
        val marker = "%02X".format(service and 0xFF)
        if (isElmError(raw) && !normalizeResponse(raw).uppercase().contains(marker)) {
            return Result.failure(IllegalStateException(normalizeResponse(raw).take(80).ifBlank { "elm_error" }))
        }
        val masks = supportMasks(raw, service, base)
        if (masks.isEmpty()) {
            return Result.failure(IllegalStateException("no_bitfield"))
        }
        val ored = IntArray(4)
        var any = false
        for (mask in masks) {
            if (mask.size < 4) continue
            any = true
            for (i in 0..3) ored[i] = ored[i] or (mask[i] and 0xFF)
        }
        if (!any) {
            return Result.failure(IllegalStateException("short_bitfield"))
        }
        val supported = linkedSetOf<Int>()
        var next: Int? = null
        val nextMarker = (base + 0x20) and 0xFF
        for (byteIndex in 0..3) {
            val b = ored[byteIndex]
            for (bit in 7 downTo 0) {
                if ((b shr bit) and 1 == 0) continue
                val offset = byteIndex * 8 + (7 - bit)
                val pid = (base + 1 + offset) and 0xFF
                if (pid == nextMarker) {
                    next = nextMarker
                } else {
                    supported.add(pid)
                }
            }
        }
        return Result.success(PidSupportBitfield(supportedPids = supported, nextBitfieldPid = next))
    }

    /** 4 data bytes of every frame whose reply is [service] [pid]. Mode 02 drops the frame byte. */
    private fun supportMasks(raw: String, service: Int, pid: Int): List<List<Int>> {
        val masks = mutableListOf<List<Int>>()
        for (frame in assembleObdResponseFrames(raw)) {
            var i = 0
            while (i + 1 < frame.size) {
                if (frame[i] == service && frame[i + 1] == pid) {
                    var data = frame.drop(i + 2)
                    if (service == 0x42 && data.isNotEmpty()) data = data.drop(1)
                    masks += data
                    break
                }
                i++
            }
        }
        return masks
    }

    /** Persist Mode 01 PID bytes as sorted uppercase hex: `04,0C,0D`. */
    fun encodeSupportedPids(pids: Set<Int>): String =
        pids.map { it and 0xFF }.toSortedSet().joinToString(",") { "%02X".format(it) }

    fun decodeSupportedPids(raw: String): Set<Int> =
        raw.split(',')
            .mapNotNull { token ->
                token.trim().takeIf { it.isNotEmpty() }?.toIntOrNull(16)?.and(0xFF)
            }
            .toSet()

    fun parseStoredDtcs(raw: String): Result<List<ObdDtc>> = parseDtcs(raw, responseHeader = 0x43)

    fun parsePendingDtcs(raw: String): Result<List<ObdDtc>> = parseDtcs(raw, responseHeader = 0x47)

    /** Mode 0A permanent DTCs (`4A`). */
    fun parsePermanentDtcs(raw: String): Result<List<ObdDtc>> = parseDtcs(raw, responseHeader = 0x4A)

    /**
     * Mode 03 (`43`) / Mode 07 (`47`) / Mode 0A (`4A`) DTC payload parser.
     */
    fun parseDtcs(raw: String, responseHeader: Int): Result<List<ObdDtc>> {
        val header = responseHeader and 0xFF
        val headerHex = "%02X".format(header)
        val normalized = normalizeResponse(raw)
        if (normalized.isBlank()) {
            return Result.failure(IllegalStateException("empty"))
        }
        val upper = normalized.uppercase()
        if (upper.contains("NO DATA")) {
            return Result.success(emptyList())
        }
        if (isElmError(raw) && !upper.contains(headerHex)) {
            return Result.failure(IllegalStateException(normalized.take(80)))
        }
        val frames = assembleObdResponseFrames(raw)
        if (frames.isEmpty()) {
            return Result.failure(IllegalStateException("no hex"))
        }
        val codes = linkedSetOf<ObdDtc>()
        for (frame in frames) {
            collectDtcsInFrame(frame, header, codes)
        }
        if (codes.isEmpty() && !upper.contains(headerHex) && !isElmError(raw)) {
            return Result.success(emptyList())
        }
        if (codes.isEmpty() && !upper.contains(headerHex) && isElmError(raw)) {
            return Result.failure(IllegalStateException(normalized.take(80)))
        }
        return Result.success(codes.toList())
    }

    /**
     * Mode 04 clear: success when response contains `44`, or a clear non-error `OK` ack.
     * Empty / garbage without `44`/`OK` is failure (avoids false clears).
     */
    fun parseClearDtcsResponse(raw: String): Result<Unit> {
        val normalized = normalizeResponse(raw)
        if (normalized.isBlank()) {
            return Result.failure(IllegalStateException("empty"))
        }
        val upper = normalized.uppercase()
        if (upper.contains("44") || extractHexBytes(raw).any { it == 0x44 }) {
            return Result.success(Unit)
        }
        if (isElmError(raw)) {
            return Result.failure(IllegalStateException(normalized.take(80)))
        }
        if (upper.contains("OK")) {
            return Result.success(Unit)
        }
        return Result.failure(IllegalStateException(normalized.take(80).ifBlank { "clear_no_ack" }))
    }

    /**
     * Mode 09 PID `02` VIN. Assembles ASCII from `49 02 [seq] …` frames (ISO-TP / ELM multi-line).
     * Returns success(null) on NO DATA; failure on hard ELM errors.
     */
    fun parseVin(raw: String): Result<String?> {
        val normalized = normalizeResponse(raw)
        if (normalized.isBlank()) {
            return Result.failure(IllegalStateException("empty"))
        }
        val upper = normalized.uppercase()
        if (upper.contains("NO DATA")) {
            return Result.success(null)
        }
        if (isElmError(raw) && !upper.contains("49")) {
            return Result.failure(IllegalStateException(normalized.take(80)))
        }
        val bytes = assembleObdPayloadBytes(raw)
        if (bytes.isEmpty()) {
            return Result.failure(IllegalStateException("no hex"))
        }
        // Collect payload bytes after each 49 02 [optional seq 01..05]
        val payload = ArrayList<Int>(24)
        var i = 0
        while (i + 1 < bytes.size) {
            if (bytes[i] == 0x49 && bytes[i + 1] == 0x02) {
                i += 2
                if (i < bytes.size && bytes[i] in 0x01..0x05) {
                    i++ // frame sequence
                }
                while (i < bytes.size && !(bytes[i] == 0x49 && i + 1 < bytes.size && bytes[i + 1] == 0x02)) {
                    payload.add(bytes[i])
                    i++
                }
                continue
            }
            i++
        }
        if (payload.isEmpty()) {
            return if (upper.contains("49")) {
                Result.failure(IllegalStateException("no_vin_payload"))
            } else {
                Result.success(null)
            }
        }
        // First payload byte is often record count (01); skip if non-printable.
        val start = if (payload.isNotEmpty() && payload[0] in 0x00..0x0F) 1 else 0
        val chars = payload.drop(start)
            .map { it and 0xFF }
            .filter { it in 0x20..0x7E }
            .map { it.toChar() }
            .joinToString("")
            .trim()
            .replace(" ", "")
        val vin = chars.take(17)
        return if (vin.length >= 11) {
            Result.success(vin)
        } else if (vin.isEmpty()) {
            Result.success(null)
        } else {
            Result.success(vin) // short / partial VIN still useful
        }
    }

    /**
     * Mode 01 PID `01` (since DTCs cleared) or `41` (this drive cycle).
     * Payload: A = MIL + DTC count; B/C/D = readiness (spark vs compression via B3).
     */
    fun parseMonitorStatus(raw: String, pid: Int): Result<ObdMonitorStatus> {
        val want = pid and 0xFF
        require(want == 0x01 || want == 0x41) { "monitor pid must be 01 or 41" }
        if (isElmError(raw) && !normalizeResponse(raw).uppercase().contains("41")) {
            return Result.failure(IllegalStateException(normalizeResponse(raw).take(80).ifBlank { "elm_error" }))
        }
        val data = parseMode01DataBytes(raw, want)
            ?: return Result.failure(IllegalStateException("no_monitor_data"))
        if (data.size < 4) {
            return Result.failure(IllegalStateException("short_monitor"))
        }
        val a = data[0].toInt() and 0xFF
        val b = data[1].toInt() and 0xFF
        val c = data[2].toInt() and 0xFF
        val d = data[3].toInt() and 0xFF
        val milOn = (a and 0x80) != 0
        val dtcCount = a and 0x7F
        val spark = (b and 0x08) == 0
        val monitors = if (spark) {
            listOf(
                item(ObdMonitorStatus.SPARK_MISFIRE, b, 0, 4),
                item(ObdMonitorStatus.SPARK_FUEL, b, 1, 5),
                item(ObdMonitorStatus.SPARK_COMPONENTS, b, 2, 6),
                item(ObdMonitorStatus.SPARK_CATALYST, c, 0, d, 0),
                item(ObdMonitorStatus.SPARK_HEATED_CATALYST, c, 1, d, 1),
                item(ObdMonitorStatus.SPARK_EVAP, c, 2, d, 2),
                item(ObdMonitorStatus.SPARK_SECONDARY_AIR, c, 3, d, 3),
                item(ObdMonitorStatus.SPARK_AC_REFRIGERANT, c, 4, d, 4),
                item(ObdMonitorStatus.SPARK_O2, c, 5, d, 5),
                item(ObdMonitorStatus.SPARK_O2_HEATER, c, 6, d, 6),
                item(ObdMonitorStatus.SPARK_EGR, c, 7, d, 7),
            )
        } else {
            listOf(
                item(ObdMonitorStatus.SPARK_MISFIRE, b, 0, 4),
                item(ObdMonitorStatus.SPARK_FUEL, b, 1, 5),
                item(ObdMonitorStatus.SPARK_COMPONENTS, b, 2, 6),
                item(ObdMonitorStatus.COMP_NMHC, c, 0, d, 0),
                item(ObdMonitorStatus.COMP_NOX, c, 1, d, 1),
                item(ObdMonitorStatus.COMP_BOOST, c, 2, d, 2),
                item(ObdMonitorStatus.COMP_EXHAUST_SENSOR, c, 3, d, 3),
                item(ObdMonitorStatus.COMP_PM_FILTER, c, 4, d, 4),
                item(ObdMonitorStatus.COMP_EGR_VVT, c, 5, d, 5),
            )
        }
        return Result.success(
            ObdMonitorStatus(
                milOn = milOn,
                confirmedDtcCount = dtcCount,
                sparkIgnition = spark,
                monitors = monitors,
            ),
        )
    }

    private fun item(id: String, availByte: Int, availBit: Int, incompleteByte: Int, incompleteBit: Int): ObdMonitorItem {
        val available = ((availByte shr availBit) and 1) == 1
        val incomplete = ((incompleteByte shr incompleteBit) and 1) == 1
        return ObdMonitorItem(id = id, available = available, complete = !incomplete)
    }

    private fun item(id: String, byte: Int, availBit: Int, incompleteBit: Int): ObdMonitorItem =
        item(id, byte, availBit, byte, incompleteBit)

    /**
     * A DTC whose high byte equals the response header is kept: lines are already
     * one frame each, so that byte is not a new header.
     * Legacy K-line/J1850 is header + 6 bytes and has no count byte.
     */
    private fun collectDtcsInFrame(bytes: List<Int>, header: Int, codes: LinkedHashSet<ObdDtc>) {
        var i = 0
        while (i < bytes.size) {
            if (bytes[i] != header) {
                i++
                continue
            }
            val countIndex = i + 1
            if (countIndex >= bytes.size) break
            if (dtcFrameHasCountByte(bytes, countIndex)) {
                val count = bytes[countIndex]
                var p = countIndex + 1
                var n = 0
                while (n < count && p + 1 < bytes.size) {
                    ObdDtc.fromBytes(bytes[p], bytes[p + 1])?.let { codes.add(it) }
                    p += 2
                    n++
                }
                i = p
            } else {
                var p = countIndex
                while (p + 1 < bytes.size) {
                    ObdDtc.fromBytes(bytes[p], bytes[p + 1])?.let { codes.add(it) }
                    p += 2
                }
                i = bytes.size
            }
        }
    }

    /**
     * [countIndex] is the first byte after the response header.
     * A count byte fits when `remaining - 1 == count * 2` (CAN single frame, or a
     * multi-frame already cut to its length marker / First Frame length), or when
     * that remainder is even, longer than the counted DTCs, and the extra tail is `00`.
     * Legacy frames have 6 bytes after the header, so `remaining - 1` is odd and
     * this returns false.
     */
    private fun dtcFrameHasCountByte(bytes: List<Int>, countIndex: Int): Boolean {
        val count = bytes[countIndex]
        if (count !in 0..16) return false
        val afterCount = bytes.size - countIndex - 1
        val needed = count * 2
        if (afterCount == needed) return true
        if (afterCount % 2 != 0 || needed >= afterCount) return false
        val tailStart = countIndex + 1 + needed
        for (j in tailStart until bytes.size) {
            if (bytes[j] != 0) return false
        }
        return true
    }

    private data class IndexedObdLine(val index: Int, val data: List<Int>)

    private data class AthObdLine(val pci: Int, val data: List<Int>, val declaredLength: Int?)

    private fun cleanObdLine(rawLine: String): String {
        var line = rawLine.uppercase().replace(">", " ")
        line = line.replace("SEARCHING...", "")
        line = line.replace(Regex("""BUS\s*INIT\s*:\s*(?:\.{3}\s*)?OK"""), "")
        line = line.replace(Regex("""NO\s*DATA"""), "")
        return line.trim()
    }

    private fun parseIndexedObdLine(line: String): IndexedObdLine? {
        val match = INDEXED_LINE.matchEntire(line) ?: return null
        val index = match.groupValues[1].toIntOrNull(16) ?: return null
        val data = hexPairs(match.groupValues[2]) ?: return null
        if (data.isEmpty()) return null
        return IndexedObdLine(index, data)
    }

    /**
     * ATH1: `7E8 10 <len> …` / `7E8 21 …` / single-frame `7E8 04 …`.
     * First Frame length is 12-bit (low nibble of the PCI plus the next byte).
     * That length byte is not payload. A single frame is cut to the PCI length
     * so CAN padding is not data.
     */
    private fun parseAthObdLine(line: String): AthObdLine? {
        val match = ATH_LINE.matchEntire(line) ?: return null
        val pci = match.groupValues[2].toIntOrNull(16) ?: return null
        val dataTokens = match.groupValues[3]
        val data = if (dataTokens.isBlank()) {
            emptyList()
        } else {
            hexPairs(dataTokens) ?: return null
        }
        return when (pci and 0xF0) {
            0x10 -> {
                if (data.isEmpty()) {
                    AthObdLine(pci, emptyList(), null)
                } else {
                    val length = ((pci and 0x0F) shl 8) or data[0]
                    AthObdLine(pci, data.drop(1), length)
                }
            }
            0x00 -> {
                val length = pci and 0x0F
                val payload = if (data.size > length) data.take(length) else data
                AthObdLine(pci, payload, length)
            }
            else -> AthObdLine(pci, data, null)
        }
    }

    /**
     * Whole line is hex byte pairs. Mixed letters (`UNABLE`, `ERROR`) and an
     * odd nibble count are rejected so a truncated reply cannot become a short
     * false payload.
     */
    private fun parsePlainHexLine(line: String): List<Int>? {
        val compact = line.replace(Regex("""\s+"""), "")
        if (compact.length < 2 || compact.length % 2 != 0) return null
        if (compact.any { it !in '0'..'9' && it !in 'A'..'F' }) return null
        return hexPairs(compact)
    }

    /**
     * Some ATH0 clones still leave the ISO-TP Single-Frame PCI (`0N`) in front of
     * the UDS payload (`0462010A…`). Strip it when the body looks like a service
     * response; leave pure payloads (`62010A…`) unchanged.
     */
    private fun stripLeadingIsoTpSingleFramePci(data: List<Int>): List<Int> {
        if (data.size < 2) return data
        val pci = data[0]
        if (pci and 0xF0 != 0x00) return data
        val len = pci and 0x0F
        if (len == 0 || len >= data.size) return data
        val body = data.subList(1, 1 + len)
        val sid = body.firstOrNull() ?: return data
        val looksLikeService =
            sid == 0x50 || sid == 0x59 || sid == 0x62 || sid == 0x7F || (sid and 0xF0) == 0x40
        return if (looksLikeService) body else data
    }

    private fun hexPairs(text: String): List<Int>? {
        val compact = text.replace(Regex("""\s+"""), "")
        if (compact.isEmpty()) return emptyList()
        if (compact.any { it !in '0'..'9' && it !in 'A'..'F' }) return null
        if (compact.length % 2 != 0) return null
        return compact.chunked(2).map { it.toInt(16) }
    }

    private val DANGEROUS_TERMINAL_SERVICES: Set<Int> = setOf(
        0x04, 0x11, 0x14, 0x27, 0x28, 0x2E, 0x31, 0x85,
    )

    private val LENGTH_MARKER: Regex = Regex("""^[0-9A-F]{3}$""")
    private val INDEXED_LINE: Regex = Regex("""^([0-9A-F]):\s*([0-9A-F][0-9A-F\s]*)$""")
    private val ATH_LINE: Regex =
        Regex("""^([0-9A-F]{3})\s+([0-9A-F]{2})(?:\s+([0-9A-F]{2}(?:\s+[0-9A-F]{2})*))?$""")
}
