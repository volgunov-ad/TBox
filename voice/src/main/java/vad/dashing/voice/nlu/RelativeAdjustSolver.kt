package vad.dashing.voice.nlu

import vad.dashing.voice.api.CatalogWriteOption
import vad.dashing.voice.api.CatalogWriteSchema
import kotlin.math.abs
import kotlin.math.round

/**
 * Maps a current signal reading + relative/absolute request onto a write option
 * or a continuous number suitable for External API invoke.
 */
object RelativeAdjustSolver {
    data class Solved(
        /** Human-facing state label when known (e.g. "22.5", "on"). */
        val state: String?,
        /** Value for can_command `value` or builtin intValue source. */
        val invokeValue: Any,
    )

    fun relative(
        current: Double,
        write: CatalogWriteSchema,
        steps: Int,
    ): Solved? {
        if (useOptionIndex(write)) {
            return relativeFromReading(current, write, steps)
        }
        val step = write.step ?: defaultStep(write)
        val desired = current + steps * step
        return absolute(desired, write)
    }

    /**
     * Options (windows, sunroof, seats) move by list index.
     * Numeric HVAC options keep the step path in [relative].
     */
    fun relativeFromReading(
        current: Any?,
        write: CatalogWriteSchema,
        steps: Int,
    ): Solved? {
        if (!useOptionIndex(write)) {
            val number = readingToDouble(current) ?: return null
            val step = write.step ?: defaultStep(write)
            return absolute(number + steps * step, write)
        }
        val index = indexOfReading(current, write.options)
        if (index < 0) return null
        val next = (index + steps).coerceIn(0, write.options.lastIndex)
        return toSolved(write.options[next])
    }

    /**
     * open/on → state `open`, else `100%`, else the first state that is not off/close.
     * close/off → `close`/`off`/`0%`.
     */
    fun optionExtreme(active: Boolean, write: CatalogWriteSchema): Solved? {
        val options = write.options
        if (options.isEmpty()) return null
        if (active) {
            options.firstOrNull { normalizeState(it.state) == "open" }?.let { return toSolved(it) }
            options.firstOrNull { parseStateNumber(it.state) == 100.0 }?.let { return toSolved(it) }
            options.firstOrNull { (it.value as? String)?.let { raw -> normalizeState(raw) == "open" } == true }
                ?.let { return toSolved(it) }
            options.firstOrNull { normalizeState(it.state) == "on" }?.let { return toSolved(it) }
            options.firstOrNull { !isClosed(it) }?.let { return toSolved(it) }
        } else {
            options.firstOrNull { normalizeState(it.state) in CLOSED_STATES }?.let { return toSolved(it) }
            options.firstOrNull { parseStateNumber(it.state) == 0.0 }?.let { return toSolved(it) }
            options.firstOrNull { (it.value as? String)?.let { raw -> normalizeState(raw) in CLOSED_STATES } == true }
                ?.let { return toSolved(it) }
        }
        return null
    }

    fun absolute(desired: Double, write: CatalogWriteSchema): Solved? {
        if (write.options.isNotEmpty()) {
            val nearest = nearestOption(write.options, desired) ?: return null
            return Solved(state = nearest.state, invokeValue = nearest.value)
        }
        // Continuous number (set_media_volume): clamp to min/max, round to step.
        val step = write.step ?: 1.0
        val min = write.min ?: Double.NEGATIVE_INFINITY
        val max = write.max ?: Double.POSITIVE_INFINITY
        var value = desired.coerceIn(min, max)
        if (step > 0) {
            value = round(value / step) * step
            value = value.coerceIn(min, max)
        }
        val asInt = if (abs(value - value.toLong()) < 1e-6) value.toLong().toInt() else null
        return if (asInt != null) {
            Solved(state = asInt.toString(), invokeValue = asInt)
        } else {
            Solved(state = formatNumber(value), invokeValue = value)
        }
    }

    fun binary(on: Boolean, write: CatalogWriteSchema): Solved? {
        val state = if (on) "on" else "off"
        val option = write.options.firstOrNull { it.state == state } ?: return null
        return Solved(state = option.state, invokeValue = option.value)
    }

    fun pulse(open: Boolean, write: CatalogWriteSchema): Solved? {
        val state = if (open) "open" else "close"
        val option = write.options.firstOrNull { it.state == state } ?: return null
        return Solved(state = option.state, invokeValue = option.value)
    }

    fun readingToDouble(value: Any?): Double? =
        when (value) {
            is Number -> value.toDouble()
            is String -> value.replace(',', '.').toDoubleOrNull()
            else -> null
        }

    private fun nearestOption(
        options: List<CatalogWriteOption>,
        desired: Double,
    ): CatalogWriteOption? =
        options
            .mapNotNull { option ->
                val number = parseStateNumber(option.state) ?: return@mapNotNull null
                option to abs(number - desired)
            }
            .minByOrNull { it.second }
            ?.first

    private fun useOptionIndex(write: CatalogWriteSchema): Boolean =
        write.kind == CatalogWriteSchema.KIND_OPTIONS && write.options.isNotEmpty()

    private fun toSolved(option: CatalogWriteOption): Solved =
        Solved(state = option.state, invokeValue = option.value)

    private fun isClosed(option: CatalogWriteOption): Boolean {
        val state = normalizeState(option.state)
        if (state in CLOSED_STATES) return true
        return parseStateNumber(option.state) == 0.0
    }

    private fun indexOfReading(current: Any?, options: List<CatalogWriteOption>): Int {
        if (current == null || options.isEmpty()) return -1
        when (current) {
            is Number -> {
                val number = current.toDouble()
                options.indexOfFirst { valuesEqual(it.value, number) }
                    .takeIf { it >= 0 }
                    ?.let { return it }
                options.indexOfFirst { parseStateNumber(it.state)?.let { state -> abs(state - number) < 0.051 } == true }
                    .takeIf { it >= 0 }
                    ?.let { return it }
                return options.mapIndexedNotNull { index, option ->
                    parseStateNumber(option.state)?.let { state -> index to abs(state - number) }
                }.minByOrNull { it.second }?.first ?: -1
            }
            is String -> {
                val token = normalizeState(current)
                options.indexOfFirst { normalizeState(it.state) == token }
                    .takeIf { it >= 0 }
                    ?.let { return it }
                options.indexOfFirst { (it.value as? String)?.let { raw -> normalizeState(raw) == token } == true }
                    .takeIf { it >= 0 }
                    ?.let { return it }
                val number = parseStateNumber(current) ?: return -1
                return indexOfReading(number, options)
            }
            else -> return -1
        }
    }

    private fun valuesEqual(value: Any, number: Double): Boolean =
        when (value) {
            is Number -> abs(value.toDouble() - number) < 0.051
            is String -> parseStateNumber(value)?.let { abs(it - number) < 0.051 } == true
            else -> false
        }

    /** Strips a trailing percent so `50%` and `50` compare as the same level. */
    private fun parseStateNumber(state: String): Double? =
        normalizeState(state).replace(',', '.').toDoubleOrNull()

    private fun normalizeState(raw: String): String =
        raw.trim().lowercase().removeSuffix("%").trim()

    private val CLOSED_STATES = setOf("off", "close", "closed", "0")

    private fun defaultStep(write: CatalogWriteSchema): Double =
        when (write.kind) {
            CatalogWriteSchema.KIND_NUMBER -> 1.0
            else -> 1.0
        }

    private fun formatNumber(value: Double): String {
        val nearest = round(value * 10.0) / 10.0
        return if (abs(nearest - nearest.toLong()) < 0.001) {
            nearest.toLong().toString()
        } else {
            String.format("%.1f", nearest)
        }
    }
}
