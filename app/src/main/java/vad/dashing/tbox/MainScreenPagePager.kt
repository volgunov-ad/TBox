package vad.dashing.tbox

/**
 * HorizontalPager page count for main-screen pages: plain list for a single page, else `n + 2`
 * with a duplicate of the last page at index 0 and a duplicate of the first at index `n + 1`
 * for wrap jumps (same pattern as [mainScreenWallpaperPagerPageCount]).
 */
fun mainScreenPagePagerPageCount(pageCount: Int): Int {
    val n = PagingStateNormalizer.normalizePageCount(pageCount)
    return if (n <= 1) 1 else n + 2
}

/**
 * Pager page index for a 1-based [logicalPage] when using [mainScreenPagePagerPageCount].
 * Real slides sit at 1..n when wrapping; a single page uses index 0.
 */
fun mainScreenPagePagerPageForLogicalPage(logicalPage: Int, pageCount: Int): Int {
    val n = PagingStateNormalizer.normalizePageCount(pageCount)
    val page = PagingStateNormalizer.normalizeCurrentPage(logicalPage, n)
    return if (n <= 1) 0 else page
}

/** Maps a wrap pager page to a 1-based logical main-screen page, or null if out of range. */
fun logicalPageFromMainScreenPagePagerPage(pagerPage: Int, pageCount: Int): Int? {
    val n = PagingStateNormalizer.normalizePageCount(pageCount)
    return when {
        n <= 1 -> if (pagerPage == 0) 1 else null
        else -> when (pagerPage) {
            0 -> n
            n + 1 -> 1
            in 1..n -> pagerPage
            else -> null
        }
    }
}
