package vad.dashing.tbox

/** Album-art size and side defaults for the full music widget layout. */
object MusicWidgetAlbumArtDisplay {
    const val DEFAULT_ALBUM_ART_COLUMN_WIDTH_PERCENT = 30
    const val MIN_ALBUM_ART_COLUMN_WIDTH_PERCENT = 20
    const val MAX_ALBUM_ART_COLUMN_WIDTH_PERCENT = 80

    const val ALBUM_ART_SIDE_LEFT = 0
    const val ALBUM_ART_SIDE_RIGHT = 1
    const val ALBUM_ART_SIDE_TOP = 2
    const val ALBUM_ART_SIDE_BOTTOM = 3
    const val DEFAULT_ALBUM_ART_SIDE = ALBUM_ART_SIDE_LEFT

    /** Max edge length for decoded MediaMetadata album art (px). */
    const val MAX_ALBUM_ART_EDGE_PX = 256

    fun normalizeAlbumArtColumnWidthPercent(raw: Int): Int =
        raw.coerceIn(MIN_ALBUM_ART_COLUMN_WIDTH_PERCENT, MAX_ALBUM_ART_COLUMN_WIDTH_PERCENT)

    /**
     * Known sides stay as stored. Missing or unknown values, including old
     * configs that only used left/right, map to [ALBUM_ART_SIDE_LEFT].
     */
    fun normalizeAlbumArtSide(raw: Int): Int = when (raw) {
        ALBUM_ART_SIDE_RIGHT,
        ALBUM_ART_SIDE_TOP,
        ALBUM_ART_SIDE_BOTTOM,
        -> raw
        else -> ALBUM_ART_SIDE_LEFT
    }

    fun isAlbumArtSideStacked(raw: Int): Boolean {
        val side = normalizeAlbumArtSide(raw)
        return side == ALBUM_ART_SIDE_TOP || side == ALBUM_ART_SIDE_BOTTOM
    }
}
