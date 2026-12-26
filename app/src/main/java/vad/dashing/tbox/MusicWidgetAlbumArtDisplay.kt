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

    /** Progress bar under the playback buttons, in dp. */
    const val MUSIC_PROGRESS_BAR_HEIGHT_DP = 3f

    /** Header title uses UNIT size scaled by this factor. */
    const val STACKED_TITLE_TEXT_SCALE = 0.8f

    /** Widget text line height is font size times this factor. */
    const val STACKED_TEXT_LINE_HEIGHT_FACTOR = 1.3f

    /**
     * Minimum stacked button-row height, in dp.
     * Previous, play, and next stay tappable; text shrinks or drops first.
     */
    const val STACKED_MIN_CONTROLS_HEIGHT_DP = 24f

    private val titleSizesSp = floatArrayOf(8f, 10f, 12f, 16f, 20f, 24f, 28f, 32f)
    private val unitSizesSp = floatArrayOf(6f, 8f, 10f, 14f, 18f, 22f, 26f, 30f)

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

    private fun steppedFontSp(containerHeightDp: Float, sizes: FloatArray): Float = when {
        containerHeightDp < 20f -> sizes[0]
        containerHeightDp < 40f -> sizes[1]
        containerHeightDp < 60f -> sizes[2]
        containerHeightDp < 80f -> sizes[3]
        containerHeightDp < 100f -> sizes[4]
        containerHeightDp < 120f -> sizes[5]
        containerHeightDp < 150f -> sizes[6]
        else -> sizes[7]
    }

    /** One header line for top/bottom, matching the player title style. */
    fun stackedTitleLineHeightDp(mainRowHeightDp: Float): Float {
        val unitSp = steppedFontSp(mainRowHeightDp, unitSizesSp) * STACKED_TITLE_TEXT_SCALE
        return unitSp * STACKED_TEXT_LINE_HEIGHT_FACTOR
    }

    /** One artist or track line for top/bottom. */
    fun stackedBodyLineHeightDp(mainRowHeightDp: Float): Float {
        return steppedFontSp(mainRowHeightDp, titleSizesSp) * STACKED_TEXT_LINE_HEIGHT_FACTOR
    }

    fun stackedReservedTextHeightDp(
        mainRowHeightDp: Float,
        showTitle: Boolean,
    ): Float {
        val body = stackedBodyLineHeightDp(mainRowHeightDp)
        val title = if (showTitle) stackedTitleLineHeightDp(mainRowHeightDp) else 0f
        return title + body + body
    }

    fun stackedMinControlsHeightDp(mainRowHeightDp: Float): Float {
        val room = (mainRowHeightDp - MUSIC_PROGRESS_BAR_HEIGHT_DP).coerceAtLeast(0f)
        return STACKED_MIN_CONTROLS_HEIGHT_DP.coerceAtMost(room)
    }

    /**
     * Button height for top/bottom. Starts from the percent of the remaining
     * row. Buttons may shrink to fit text, but not below
     * [STACKED_MIN_CONTROLS_HEIGHT_DP]. If even that floor cannot leave room
     * for the text lines, buttons stay at least that tall.
     */
    fun stackedControlsHeightDp(
        mainRowHeightDp: Float,
        controlsHeightPercent: Int,
        showTitle: Boolean,
    ): Float = stackedMainLayoutDp(
        mainRowHeightDp,
        controlsHeightPercent,
        showTitle,
    ).buttonsDp

    data class StackedTextRowHeightsDp(
        val titleDp: Float,
        val artistDp: Float,
        val trackDp: Float,
    )

    data class StackedMainLayoutDp(
        val buttonsDp: Float,
        val titleDp: Float,
        val artistDp: Float,
        val trackDp: Float,
    )

    /**
     * Text row heights for top/bottom after buttons and the progress bar.
     * Each visible row gets at least one line when the remaining space allows.
     * If not, the title drops first, then the artist; the track stays last.
     */
    fun stackedTextRowHeightsDp(
        mainRowHeightDp: Float,
        controlsHeightPercent: Int,
        showTitle: Boolean,
    ): StackedTextRowHeightsDp {
        val layout = stackedMainLayoutDp(
            mainRowHeightDp,
            controlsHeightPercent,
            showTitle,
        )
        return StackedTextRowHeightsDp(
            titleDp = layout.titleDp,
            artistDp = layout.artistDp,
            trackDp = layout.trackDp,
        )
    }

    fun stackedMainLayoutDp(
        mainRowHeightDp: Float,
        controlsHeightPercent: Int,
        showTitle: Boolean,
    ): StackedMainLayoutDp {
        val progress = MUSIC_PROGRESS_BAR_HEIGHT_DP
        val roomForButtons = (mainRowHeightDp - progress).coerceAtLeast(0f)
        val minButtons = stackedMinControlsHeightDp(mainRowHeightDp)
        val requested = (mainRowHeightDp * (controlsHeightPercent / 100f))
            .coerceIn(0f, roomForButtons)
        val titleMin = if (showTitle) stackedTitleLineHeightDp(mainRowHeightDp) else 0f
        val bodyMin = stackedBodyLineHeightDp(mainRowHeightDp)
        val textMins = titleMin + bodyMin + bodyMin
        val maxButtonsKeepingText = (mainRowHeightDp - textMins - progress).coerceAtLeast(0f)
        val buttons = if (maxButtonsKeepingText >= minButtons) {
            requested.coerceAtMost(maxButtonsKeepingText).coerceAtLeast(minButtons)
        } else {
            requested.coerceAtLeast(minButtons)
        }
        val textBudget = (mainRowHeightDp - buttons - progress).coerceAtLeast(0f)
        val text = allocateStackedTextRowsDp(textBudget, titleMin, bodyMin, showTitle)
        return StackedMainLayoutDp(
            buttonsDp = buttons,
            titleDp = text.titleDp,
            artistDp = text.artistDp,
            trackDp = text.trackDp,
        )
    }

    /**
     * Font container for a stacked text row. Uses the remaining-row height
     * while the row still fits one line; otherwise the shorter row height.
     */
    fun stackedTextContainerHeightDp(
        mainRowHeightDp: Float,
        rowHeightDp: Float,
        lineHeightDp: Float,
    ): Float {
        if (rowHeightDp <= 0f) return 0f
        return if (rowHeightDp + 0.001f < lineHeightDp) rowHeightDp else mainRowHeightDp
    }

    private fun allocateStackedTextRowsDp(
        textBudget: Float,
        titleMin: Float,
        bodyMin: Float,
        showTitle: Boolean,
    ): StackedTextRowHeightsDp {
        if (textBudget <= 0f || bodyMin <= 0f) {
            return StackedTextRowHeightsDp(0f, 0f, 0f)
        }
        val title = if (showTitle) titleMin else 0f
        val fullSum = title + bodyMin + bodyMin
        if (textBudget >= fullSum) {
            val extra = textBudget - fullSum
            val titleWeight = if (showTitle) 1f else 0f
            val weightSum = titleWeight + 1.5f + 1.5f
            return StackedTextRowHeightsDp(
                titleDp = title + extra * (titleWeight / weightSum),
                artistDp = bodyMin + extra * (1.5f / weightSum),
                trackDp = bodyMin + extra * (1.5f / weightSum),
            )
        }
        if (showTitle && textBudget >= bodyMin + bodyMin) {
            val extra = textBudget - bodyMin - bodyMin
            return StackedTextRowHeightsDp(
                titleDp = 0f,
                artistDp = bodyMin + extra * 0.5f,
                trackDp = bodyMin + extra * 0.5f,
            )
        }
        return StackedTextRowHeightsDp(
            titleDp = 0f,
            artistDp = 0f,
            trackDp = textBudget,
        )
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
