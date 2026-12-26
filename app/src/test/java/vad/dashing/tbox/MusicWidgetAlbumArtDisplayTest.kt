package vad.dashing.tbox

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.json.JSONArray
import org.json.JSONObject

class MusicWidgetAlbumArtDisplayTest {

    @Test
    fun floatingDashboardWidgetConfig_albumArtDefaults() {
        val cfg = FloatingDashboardWidgetConfig(dataKey = MUSIC_WIDGET_DATA_KEY)
        assertFalse(cfg.mediaShowAlbumArt)
        assertFalse(cfg.mediaFollowPlayback)
        assertFalse(cfg.mediaShowLikeButton)
        assertEquals(
            MusicWidgetAlbumArtDisplay.DEFAULT_ALBUM_ART_COLUMN_WIDTH_PERCENT,
            cfg.mediaAlbumArtColumnWidthPercent,
        )
        assertEquals(
            MusicWidgetAlbumArtDisplay.DEFAULT_ALBUM_ART_SIDE,
            cfg.mediaAlbumArtSide,
        )
        assertTrue(cfg.mediaShowPlayerHeaderIcon)
        assertTrue(cfg.mediaShowTrackInfo)
        assertEquals(null, cfg.mediaControlsHeightPercent)
    }

    @Test
    fun resolveControlsHeightPercent_usesTypeDefaults() {
        assertEquals(
            MusicWidgetControlsDisplay.DEFAULT_STANDARD_CONTROLS_HEIGHT_PERCENT,
            MusicWidgetControlsDisplay.resolveControlsHeightPercent(MUSIC_WIDGET_DATA_KEY, null),
        )
        assertEquals(
            MusicWidgetControlsDisplay.DEFAULT_COVER_CONTROLS_HEIGHT_PERCENT,
            MusicWidgetControlsDisplay.resolveControlsHeightPercent(
                MUSIC_COVER_WIDGET_DATA_KEY,
                null,
            ),
        )
    }

    @Test
    fun normalizeControlsHeightPercent_clampsToRange() {
        assertEquals(5, MusicWidgetControlsDisplay.normalizeControlsHeightPercent(1))
        assertEquals(25, MusicWidgetControlsDisplay.normalizeControlsHeightPercent(25))
        assertEquals(50, MusicWidgetControlsDisplay.normalizeControlsHeightPercent(99))
    }

    @Test
    fun normalizeAlbumArtColumnWidthPercent_clampsToRange() {
        assertEquals(20, MusicWidgetAlbumArtDisplay.normalizeAlbumArtColumnWidthPercent(5))
        assertEquals(30, MusicWidgetAlbumArtDisplay.normalizeAlbumArtColumnWidthPercent(30))
        assertEquals(80, MusicWidgetAlbumArtDisplay.normalizeAlbumArtColumnWidthPercent(95))
    }

    @Test
    fun normalizeAlbumArtSide_keepsKnownSidesAndMapsUnknownToLeft() {
        assertEquals(
            MusicWidgetAlbumArtDisplay.ALBUM_ART_SIDE_LEFT,
            MusicWidgetAlbumArtDisplay.normalizeAlbumArtSide(-1),
        )
        assertEquals(
            MusicWidgetAlbumArtDisplay.ALBUM_ART_SIDE_LEFT,
            MusicWidgetAlbumArtDisplay.normalizeAlbumArtSide(
                MusicWidgetAlbumArtDisplay.ALBUM_ART_SIDE_LEFT
            ),
        )
        assertEquals(
            MusicWidgetAlbumArtDisplay.ALBUM_ART_SIDE_RIGHT,
            MusicWidgetAlbumArtDisplay.normalizeAlbumArtSide(
                MusicWidgetAlbumArtDisplay.ALBUM_ART_SIDE_RIGHT
            ),
        )
        assertEquals(
            MusicWidgetAlbumArtDisplay.ALBUM_ART_SIDE_TOP,
            MusicWidgetAlbumArtDisplay.normalizeAlbumArtSide(
                MusicWidgetAlbumArtDisplay.ALBUM_ART_SIDE_TOP
            ),
        )
        assertEquals(
            MusicWidgetAlbumArtDisplay.ALBUM_ART_SIDE_BOTTOM,
            MusicWidgetAlbumArtDisplay.normalizeAlbumArtSide(
                MusicWidgetAlbumArtDisplay.ALBUM_ART_SIDE_BOTTOM
            ),
        )
        assertEquals(
            MusicWidgetAlbumArtDisplay.ALBUM_ART_SIDE_LEFT,
            MusicWidgetAlbumArtDisplay.normalizeAlbumArtSide(99),
        )
    }

    @Test
    fun isAlbumArtSideStacked_onlyTopAndBottom() {
        assertFalse(
            MusicWidgetAlbumArtDisplay.isAlbumArtSideStacked(
                MusicWidgetAlbumArtDisplay.ALBUM_ART_SIDE_LEFT
            ),
        )
        assertFalse(
            MusicWidgetAlbumArtDisplay.isAlbumArtSideStacked(
                MusicWidgetAlbumArtDisplay.ALBUM_ART_SIDE_RIGHT
            ),
        )
        assertTrue(
            MusicWidgetAlbumArtDisplay.isAlbumArtSideStacked(
                MusicWidgetAlbumArtDisplay.ALBUM_ART_SIDE_TOP
            ),
        )
        assertTrue(
            MusicWidgetAlbumArtDisplay.isAlbumArtSideStacked(
                MusicWidgetAlbumArtDisplay.ALBUM_ART_SIDE_BOTTOM
            ),
        )
        assertFalse(MusicWidgetAlbumArtDisplay.isAlbumArtSideStacked(99))
    }

    @Test
    fun stackedRowHeights_splitPaddedTileAt20_30_80() {
        val tile = 200f
        val content = 188f
        assertEquals(content, MusicWidgetAlbumArtDisplay.stackedLayoutContentHeightDp(tile), 0.001f)

        assertEquals(37.6f, MusicWidgetAlbumArtDisplay.stackedAlbumArtRowHeightDp(tile, 20), 0.001f)
        assertEquals(150.4f, MusicWidgetAlbumArtDisplay.stackedMainRowHeightDp(tile, 20), 0.001f)

        assertEquals(56.4f, MusicWidgetAlbumArtDisplay.stackedAlbumArtRowHeightDp(tile, 30), 0.001f)
        assertEquals(131.6f, MusicWidgetAlbumArtDisplay.stackedMainRowHeightDp(tile, 30), 0.001f)

        assertEquals(150.4f, MusicWidgetAlbumArtDisplay.stackedAlbumArtRowHeightDp(tile, 80), 0.001f)
        assertEquals(37.6f, MusicWidgetAlbumArtDisplay.stackedMainRowHeightDp(tile, 80), 0.001f)
    }

    @Test
    fun mainColumnAvailableHeightDp_usesRemainingRowOnlyWhenStacked() {
        val tile = 200f
        assertEquals(
            tile,
            MusicWidgetAlbumArtDisplay.mainColumnAvailableHeightDp(
                tileHeightDp = tile,
                albumArtSide = MusicWidgetAlbumArtDisplay.ALBUM_ART_SIDE_LEFT,
                albumArtSizePercent = 30,
                showAlbumArt = true,
            ),
            0.001f,
        )
        assertEquals(
            tile,
            MusicWidgetAlbumArtDisplay.mainColumnAvailableHeightDp(
                tileHeightDp = tile,
                albumArtSide = MusicWidgetAlbumArtDisplay.ALBUM_ART_SIDE_RIGHT,
                albumArtSizePercent = 80,
                showAlbumArt = true,
            ),
            0.001f,
        )
        assertEquals(
            tile,
            MusicWidgetAlbumArtDisplay.mainColumnAvailableHeightDp(
                tileHeightDp = tile,
                albumArtSide = MusicWidgetAlbumArtDisplay.ALBUM_ART_SIDE_TOP,
                albumArtSizePercent = 30,
                showAlbumArt = false,
            ),
            0.001f,
        )
        assertEquals(
            131.6f,
            MusicWidgetAlbumArtDisplay.mainColumnAvailableHeightDp(
                tileHeightDp = tile,
                albumArtSide = MusicWidgetAlbumArtDisplay.ALBUM_ART_SIDE_TOP,
                albumArtSizePercent = 30,
                showAlbumArt = true,
            ),
            0.001f,
        )
        assertEquals(
            37.6f,
            MusicWidgetAlbumArtDisplay.mainColumnAvailableHeightDp(
                tileHeightDp = tile,
                albumArtSide = MusicWidgetAlbumArtDisplay.ALBUM_ART_SIDE_BOTTOM,
                albumArtSizePercent = 80,
                showAlbumArt = true,
            ),
            0.001f,
        )
    }

    @Test
    fun stackedControlsHeight_isShareOfRemainingRow() {
        val tile = 200f
        val controlsPercent = 35
        val stackedMain = MusicWidgetAlbumArtDisplay.stackedMainRowHeightDp(tile, 30)
        val stackedButtons = MusicWidgetAlbumArtDisplay.stackedControlsHeightDp(
            stackedMain,
            controlsPercent,
            showTitle = false,
        )
        val tileButtons = tile * (controlsPercent / 100f)
        assertEquals(46.06f, stackedButtons, 0.001f)
        assertEquals(70f, tileButtons, 0.001f)
        assertTrue(stackedButtons < tileButtons)
        assertTrue(stackedMain - stackedButtons > 40f)
    }

    @Test
    fun stackedTextRows_keepOneLineAt30WithTitle() {
        val tile = 200f
        val controlsPercent = 35
        val main30 = MusicWidgetAlbumArtDisplay.stackedMainRowHeightDp(tile, 30)
        val title30 = MusicWidgetAlbumArtDisplay.stackedTitleLineHeightDp(main30)
        val body30 = MusicWidgetAlbumArtDisplay.stackedBodyLineHeightDp(main30)
        val layout30 = MusicWidgetAlbumArtDisplay.stackedMainLayoutDp(
            main30,
            controlsPercent,
            showTitle = true,
        )
        assertEquals(27.04f, title30, 0.001f)
        assertEquals(36.4f, body30, 0.001f)
        assertEquals(28.76f, layout30.buttonsDp, 0.001f)
        assertTrue(layout30.titleDp + 0.001f >= title30)
        assertTrue(layout30.artistDp + 0.001f >= body30)
        assertTrue(layout30.trackDp + 0.001f >= body30)
        assertTrue(
            layout30.buttonsDp >= MusicWidgetAlbumArtDisplay.STACKED_MIN_CONTROLS_HEIGHT_DP,
        )
    }

    @Test
    fun stackedButtons_stayTappableAt80WithTitle() {
        val tile = 200f
        val controlsPercent = 35
        val main80 = MusicWidgetAlbumArtDisplay.stackedMainRowHeightDp(tile, 80)
        val layout80 = MusicWidgetAlbumArtDisplay.stackedMainLayoutDp(
            main80,
            controlsPercent,
            showTitle = true,
        )
        assertEquals(37.6f, main80, 0.001f)
        assertEquals(24f, layout80.buttonsDp, 0.001f)
        assertTrue(
            layout80.buttonsDp >= MusicWidgetAlbumArtDisplay.STACKED_MIN_CONTROLS_HEIGHT_DP,
        )
        assertEquals(0f, layout80.titleDp, 0.001f)
        assertEquals(0f, layout80.artistDp, 0.001f)
        assertEquals(10.6f, layout80.trackDp, 0.001f)
        assertTrue(layout80.buttonsDp > main80 * (controlsPercent / 100f))
    }

    @Test
    fun stackedTextRows_withoutTitleKeepShareWhenLinesFit() {
        val main30 = MusicWidgetAlbumArtDisplay.stackedMainRowHeightDp(200f, 30)
        val rows = MusicWidgetAlbumArtDisplay.stackedTextRowHeightsDp(
            main30,
            35,
            showTitle = false,
        )
        val body = MusicWidgetAlbumArtDisplay.stackedBodyLineHeightDp(main30)
        assertEquals(0f, rows.titleDp, 0.001f)
        assertTrue(rows.artistDp + 0.001f >= body)
        assertTrue(rows.trackDp + 0.001f >= body)
        assertEquals(
            main30 * 0.35f,
            MusicWidgetAlbumArtDisplay.stackedControlsHeightDp(main30, 35, showTitle = false),
            0.001f,
        )
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class WidgetConfigCodecAlbumArtTest {

    @Test
    fun roundTrip_albumArtFields_fullMusicWidget() {
        val original = listOf(
            FloatingDashboardWidgetConfig(
                dataKey = MUSIC_WIDGET_DATA_KEY,
                mediaPlayers = listOf("ru.yandex.music"),
                mediaFollowPlayback = true,
                mediaShowLikeButton = true,
                mediaShowAlbumArt = true,
                mediaAlbumArtColumnWidthPercent = 40,
                mediaAlbumArtSide = MusicWidgetAlbumArtDisplay.ALBUM_ART_SIDE_RIGHT,
                mediaShowPlayerHeaderIcon = false,
                mediaControlsHeightPercent = 40,
            ),
        )
        val parsed = parseWidgetConfigsFromString(serializeWidgetConfigs(original))
        assertEquals(1, parsed.size)
        val cfg = parsed[0]
        assertTrue(cfg.mediaFollowPlayback)
        assertTrue(cfg.mediaShowLikeButton)
        assertTrue(cfg.mediaShowAlbumArt)
        assertEquals(40, cfg.mediaAlbumArtColumnWidthPercent)
        assertEquals(MusicWidgetAlbumArtDisplay.ALBUM_ART_SIDE_RIGHT, cfg.mediaAlbumArtSide)
        assertFalse(cfg.mediaShowPlayerHeaderIcon)
        assertEquals(40, cfg.mediaControlsHeightPercent)
    }

    @Test
    fun roundTrip_albumArtTopAndBottomSides() {
        for (side in listOf(
            MusicWidgetAlbumArtDisplay.ALBUM_ART_SIDE_TOP,
            MusicWidgetAlbumArtDisplay.ALBUM_ART_SIDE_BOTTOM,
        )) {
            val original = listOf(
                FloatingDashboardWidgetConfig(
                    dataKey = MUSIC_WIDGET_DATA_KEY,
                    mediaPlayers = listOf("ru.yandex.music"),
                    mediaShowAlbumArt = true,
                    mediaAlbumArtColumnWidthPercent = 45,
                    mediaAlbumArtSide = side,
                ),
            )
            val parsed = parseWidgetConfigsFromString(serializeWidgetConfigs(original)).single()
            assertTrue(parsed.mediaShowAlbumArt)
            assertEquals(45, parsed.mediaAlbumArtColumnWidthPercent)
            assertEquals(side, parsed.mediaAlbumArtSide)
        }
    }

    @Test
    fun encode_omitsAlbumArtDefaults() {
        val json = serializeWidgetConfigs(
            listOf(
                FloatingDashboardWidgetConfig(
                    dataKey = MUSIC_WIDGET_DATA_KEY,
                    mediaPlayers = listOf("ru.yandex.music"),
                    mediaFollowPlayback = false,
                    mediaShowLikeButton = false,
                    mediaShowAlbumArt = false,
                    mediaAlbumArtColumnWidthPercent =
                        MusicWidgetAlbumArtDisplay.DEFAULT_ALBUM_ART_COLUMN_WIDTH_PERCENT,
                    mediaAlbumArtSide = MusicWidgetAlbumArtDisplay.DEFAULT_ALBUM_ART_SIDE,
                    mediaShowPlayerHeaderIcon = true,
                    mediaControlsHeightPercent =
                        MusicWidgetControlsDisplay.DEFAULT_STANDARD_CONTROLS_HEIGHT_PERCENT,
                ),
            ),
        )
        val obj = JSONArray(json).getJSONObject(0)
        assertFalse(obj.has("mediaFollowPlayback"))
        assertFalse(obj.has("mediaShowLikeButton"))
        assertFalse(obj.has("mediaShowAlbumArt"))
        assertFalse(obj.has("mediaAlbumArtColumnWidthPercent"))
        assertFalse(obj.has("mediaAlbumArtSide"))
        assertFalse(obj.has("mediaShowPlayerHeaderIcon"))
        assertFalse(obj.has("mediaControlsHeightPercent"))
    }

    @Test
    fun encode_omitsAlbumArtForButtonsOnlyWidget() {
        val json = serializeWidgetConfigs(
            listOf(
                FloatingDashboardWidgetConfig(
                    dataKey = MUSIC_BUTTONS_WIDGET_HORIZONTAL_DATA_KEY,
                    mediaPlayers = listOf("ru.yandex.music"),
                    mediaFollowPlayback = true,
                    mediaShowAlbumArt = true,
                    mediaAlbumArtColumnWidthPercent = 50,
                    mediaAlbumArtSide = MusicWidgetAlbumArtDisplay.ALBUM_ART_SIDE_RIGHT,
                    mediaShowPlayerHeaderIcon = false,
                    mediaShowTrackInfo = false,
                    mediaControlsHeightPercent = 40,
                ),
            ),
        )
        val obj = JSONArray(json).getJSONObject(0)
        assertTrue(obj.optBoolean("mediaFollowPlayback"))
        assertFalse(obj.has("mediaShowAlbumArt"))
        assertFalse(obj.has("mediaAlbumArtColumnWidthPercent"))
        assertFalse(obj.has("mediaAlbumArtSide"))
        assertFalse(obj.has("mediaShowPlayerHeaderIcon"))
        assertFalse(obj.has("mediaShowTrackInfo"))
        assertFalse(obj.has("mediaControlsHeightPercent"))
    }

    @Test
    fun roundTrip_squareWidget_keepsAlbumArtToggleWithoutLayoutSettings() {
        val original = FloatingDashboardWidgetConfig(
            dataKey = MUSIC_SQUARE_WIDGET_DATA_KEY,
            mediaPlayers = listOf("ru.yandex.music"),
            mediaShowAlbumArt = true,
            mediaAlbumArtColumnWidthPercent = 50,
            mediaAlbumArtSide = MusicWidgetAlbumArtDisplay.ALBUM_ART_SIDE_RIGHT,
            mediaShowPlayerHeaderIcon = false,
            mediaShowLikeButton = true,
            mediaControlsHeightPercent = 40,
        )
        val parsed = parseWidgetConfigsFromString(
            serializeWidgetConfigs(listOf(original))
        ).single()

        assertTrue(parsed.mediaShowAlbumArt)
        assertEquals(
            MusicWidgetAlbumArtDisplay.DEFAULT_ALBUM_ART_COLUMN_WIDTH_PERCENT,
            parsed.mediaAlbumArtColumnWidthPercent,
        )
        assertEquals(
            MusicWidgetAlbumArtDisplay.DEFAULT_ALBUM_ART_SIDE,
            parsed.mediaAlbumArtSide,
        )
        assertFalse(parsed.mediaShowPlayerHeaderIcon)
        assertTrue(parsed.mediaShowLikeButton)
        assertEquals(null, parsed.mediaControlsHeightPercent)
    }

    @Test
    fun roundTrip_coverWidget_keepsHeaderIconButIgnoresColumnSettings() {
        val original = FloatingDashboardWidgetConfig(
            dataKey = MUSIC_COVER_WIDGET_DATA_KEY,
            mediaPlayers = listOf("ru.yandex.music"),
            mediaFollowPlayback = true,
            mediaShowAlbumArt = true,
            mediaAlbumArtColumnWidthPercent = 50,
            mediaAlbumArtSide = MusicWidgetAlbumArtDisplay.ALBUM_ART_SIDE_RIGHT,
            mediaShowPlayerHeaderIcon = false,
            mediaShowTrackInfo = false,
            mediaControlsHeightPercent = 20,
        )

        val parsed = parseWidgetConfigsFromString(
            serializeWidgetConfigs(listOf(original))
        ).single()

        assertTrue(parsed.mediaFollowPlayback)
        assertFalse(parsed.mediaShowAlbumArt)
        assertEquals(
            MusicWidgetAlbumArtDisplay.DEFAULT_ALBUM_ART_COLUMN_WIDTH_PERCENT,
            parsed.mediaAlbumArtColumnWidthPercent,
        )
        assertEquals(
            MusicWidgetAlbumArtDisplay.DEFAULT_ALBUM_ART_SIDE,
            parsed.mediaAlbumArtSide,
        )
        assertFalse(parsed.mediaShowPlayerHeaderIcon)
        assertFalse(parsed.mediaShowTrackInfo)
        assertEquals(20, parsed.mediaControlsHeightPercent)
    }

    @Test
    fun encode_omitsCoverTrackInfoDefault() {
        val json = serializeWidgetConfigs(
            listOf(
                FloatingDashboardWidgetConfig(
                    dataKey = MUSIC_COVER_WIDGET_DATA_KEY,
                    mediaPlayers = listOf("ru.yandex.music"),
                    mediaShowTrackInfo = true,
                ),
            ),
        )
        val obj = JSONArray(json).getJSONObject(0)
        assertFalse(obj.has("mediaShowTrackInfo"))
    }

    @Test
    fun encode_omitsCoverControlsHeightDefault() {
        val json = serializeWidgetConfigs(
            listOf(
                FloatingDashboardWidgetConfig(
                    dataKey = MUSIC_COVER_WIDGET_DATA_KEY,
                    mediaPlayers = listOf("ru.yandex.music"),
                    mediaControlsHeightPercent =
                        MusicWidgetControlsDisplay.DEFAULT_COVER_CONTROLS_HEIGHT_PERCENT,
                ),
            ),
        )
        val obj = JSONArray(json).getJSONObject(0)
        assertFalse(obj.has("mediaControlsHeightPercent"))
    }

    @Test
    fun decode_missingAlbumArtSide_staysLeft() {
        val json = JSONArray()
            .put(
                JSONObject()
                    .put("dataKey", MUSIC_WIDGET_DATA_KEY)
                    .put("mediaShowAlbumArt", true)
                    .put("mediaAlbumArtColumnWidthPercent", 40),
            )
            .toString()
        val cfg = parseWidgetConfigsFromString(json).single()
        assertTrue(cfg.mediaShowAlbumArt)
        assertEquals(40, cfg.mediaAlbumArtColumnWidthPercent)
        assertEquals(
            MusicWidgetAlbumArtDisplay.ALBUM_ART_SIDE_LEFT,
            cfg.mediaAlbumArtSide,
        )
    }

    @Test
    fun decode_legacyLeftAndRightSides_unchanged() {
        for (side in listOf(
            MusicWidgetAlbumArtDisplay.ALBUM_ART_SIDE_LEFT,
            MusicWidgetAlbumArtDisplay.ALBUM_ART_SIDE_RIGHT,
        )) {
            val json = JSONArray()
                .put(
                    JSONObject()
                        .put("dataKey", MUSIC_WIDGET_DATA_KEY)
                        .put("mediaShowAlbumArt", true)
                        .put("mediaAlbumArtSide", side),
                )
                .toString()
            val cfg = parseWidgetConfigsFromString(json).single()
            assertEquals(side, cfg.mediaAlbumArtSide)
        }
    }

    @Test
    fun decode_unknownAlbumArtSide_mapsToLeft() {
        val json = JSONArray()
            .put(
                JSONObject()
                    .put("dataKey", MUSIC_WIDGET_DATA_KEY)
                    .put("mediaShowAlbumArt", true)
                    .put("mediaAlbumArtSide", 99),
            )
            .toString()
        val cfg = parseWidgetConfigsFromString(json).single()
        assertEquals(
            MusicWidgetAlbumArtDisplay.ALBUM_ART_SIDE_LEFT,
            cfg.mediaAlbumArtSide,
        )
    }

    @Test
    fun decode_clampsAlbumArtColumnWidth() {
        val json = JSONArray()
            .put(
                JSONObject()
                    .put("dataKey", MUSIC_WIDGET_DATA_KEY)
                    .put("mediaShowAlbumArt", true)
                    .put("mediaAlbumArtColumnWidthPercent", 99),
            )
            .toString()
        val cfg = parseWidgetConfigsFromString(json).single()
        assertTrue(cfg.mediaShowAlbumArt)
        assertEquals(
            MusicWidgetAlbumArtDisplay.MAX_ALBUM_ART_COLUMN_WIDTH_PERCENT,
            cfg.mediaAlbumArtColumnWidthPercent,
        )
    }

    @Test
    fun decode_clampsControlsHeightPercent() {
        val json = JSONArray()
            .put(
                JSONObject()
                    .put("dataKey", MUSIC_WIDGET_DATA_KEY)
                    .put("mediaControlsHeightPercent", 99),
            )
            .toString()
        val cfg = parseWidgetConfigsFromString(json).single()
        assertEquals(
            MusicWidgetControlsDisplay.MAX_CONTROLS_HEIGHT_PERCENT,
            cfg.mediaControlsHeightPercent,
        )
    }

    @Test
    fun decode_ignoresAlbumArtOnNonFullMusicWidget() {
        val json = JSONArray()
            .put(
                JSONObject()
                    .put("dataKey", MUSIC_BUTTONS_WIDGET_VERTICAL_DATA_KEY)
                    .put("mediaShowAlbumArt", true)
                    .put("mediaAlbumArtColumnWidthPercent", 50)
                    .put("mediaAlbumArtSide", MusicWidgetAlbumArtDisplay.ALBUM_ART_SIDE_RIGHT)
                    .put("mediaShowPlayerHeaderIcon", false)
                    .put("mediaControlsHeightPercent", 40),
            )
            .toString()
        val cfg = parseWidgetConfigsFromString(json).single()
        assertFalse(cfg.mediaShowAlbumArt)
        assertEquals(
            MusicWidgetAlbumArtDisplay.DEFAULT_ALBUM_ART_COLUMN_WIDTH_PERCENT,
            cfg.mediaAlbumArtColumnWidthPercent,
        )
        assertEquals(
            MusicWidgetAlbumArtDisplay.DEFAULT_ALBUM_ART_SIDE,
            cfg.mediaAlbumArtSide,
        )
        assertTrue(cfg.mediaShowPlayerHeaderIcon)
        assertEquals(null, cfg.mediaControlsHeightPercent)
    }
}
