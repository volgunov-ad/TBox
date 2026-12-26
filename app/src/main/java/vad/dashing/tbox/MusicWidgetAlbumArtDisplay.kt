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

    /** Outer padding of the full music widget album-art layout, in dp. */
    const val ALBUM_ART_LAYOUT_PADDING_DP = 6f

    fun normalizeAlbumArtColumnWidthPercent(raw: Int): Int =
        raw.coerceIn(MIN_ALBUM_ART_COLUMN_WIDTH_PERCENT, MAX_ALBUM_ART_COLUMN_WIDTH_PERCENT)

    /** Inner height of the padded album-art layout. */
    fun stackedLayoutContentHeightDp(
        tileHeightDp: Float,
        paddingDp: Float = ALBUM_ART_LAYOUT_PADDING_DP,
    ): Float = (tileHeightDp - paddingDp * 2f).coerceAtLeast(0f)

    /** Cover row height for top/bottom, after layout padding. */
    fun stackedAlbumArtRowHeightDp(
        tileHeightDp: Float,
        albumArtSizePercent: Int,
        paddingDp: Float = ALBUM_ART_LAYOUT_PADDING_DP,
    ): Float {
        val percent = normalizeAlbumArtColumnWidthPercent(albumArtSizePercent)
        return stackedLayoutContentHeightDp(tileHeightDp, paddingDp) * percent / 100f
    }

    /**
     * Title-and-controls row height for top/bottom.
     * Text size and button height use this row, not the whole tile.
     */
    fun stackedMainRowHeightDp(
        tileHeightDp: Float,
        albumArtSizePercent: Int,
        paddingDp: Float = ALBUM_ART_LAYOUT_PADDING_DP,
    ): Float {
        val percent = normalizeAlbumArtColumnWidthPercent(albumArtSizePercent)
        return stackedLayoutContentHeightDp(tileHeightDp, paddingDp) * (100 - percent) / 100f
    }

    /**
     * Height passed into the title/controls column.
     * Left/right keep the tile height. Top/bottom use the remaining row.
     */
    fun mainColumnAvailableHeightDp(
        tileHeightDp: Float,
        albumArtSide: Int,
        albumArtSizePercent: Int,
        showAlbumArt: Boolean,
        paddingDp: Float = ALBUM_ART_LAYOUT_PADDING_DP,
    ): Float {
        if (!showAlbumArt || !isAlbumArtSideStacked(albumArtSide)) {
            return tileHeightDp
        }
        return stackedMainRowHeightDp(tileHeightDp, albumArtSizePercent, paddingDp)
    }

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
