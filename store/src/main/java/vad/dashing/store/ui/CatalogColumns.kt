package vad.dashing.store.ui

/**
 * Two catalog columns when the list pane is wide enough for two cards
 * (icon + title + action). Below this, keep the current single column.
 *
 * Head-unit fullscreen is 1920×1080 at 160 dpi (1920 dp). The A10 launcher
 * window is 1327 dp wide. Typical phone portrait is under 840 dp.
 */
const val CATALOG_TWO_COLUMN_MIN_WIDTH_DP = 840

fun catalogColumnCount(widthDp: Int): Int =
    if (widthDp >= CATALOG_TWO_COLUMN_MIN_WIDTH_DP) 2 else 1
