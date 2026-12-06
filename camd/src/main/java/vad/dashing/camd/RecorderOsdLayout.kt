package vad.dashing.camd

/**
 * Stacks enabled OSD lines into corners.
 * Same corner → top-to-bottom order: date → speed → coords.
 */
object RecorderOsdLayout {
    fun stack(
        settings: RecorderOsdSettings,
        dateText: String?,
        speedText: String?,
        coordsText: String?,
    ): Map<RecorderOsdCorner, List<String>> {
        val buckets = LinkedHashMap<RecorderOsdCorner, MutableList<String>>()
        fun add(corner: RecorderOsdCorner, text: String?) {
            if (text.isNullOrBlank()) return
            buckets.getOrPut(corner) { ArrayList(3) }.add(text)
        }
        if (settings.dateEnabled) add(settings.dateCorner, dateText)
        if (settings.speedEnabled) add(settings.speedCorner, speedText)
        if (settings.coordsEnabled) add(settings.coordsCorner, coordsText)
        return buckets
    }
}
