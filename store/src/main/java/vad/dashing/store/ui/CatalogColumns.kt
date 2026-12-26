package vad.dashing.store.ui

/**
 * Two catalog columns when the list pane is wide enough for two cards
 * (icon + title + action). Below this, keep the current single column.
 *
 * 1100 dp matches the previous single-column content cap, so each card stays
 * about as wide as the old full-width card. Head-unit fullscreen is 1920 dp;
 * the A10 launcher window is 1327 dp.
 */
const val CATALOG_TWO_COLUMN_MIN_WIDTH_DP = 1100

fun catalogColumnCount(widthDp: Int): Int =
    if (widthDp >= CATALOG_TWO_COLUMN_MIN_WIDTH_DP) 2 else 1
