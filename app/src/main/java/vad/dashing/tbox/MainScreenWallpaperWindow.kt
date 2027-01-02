package vad.dashing.tbox

/**
 * Wallpapers to keep decoded, in decode order: the shown one, its swipe neighbours, then
 * [extraNames] (wallpapers of the adjacent main-screen pages). A full-screen bitmap costs
 * 8–24 MB, so the rest of the folder is not held in memory.
 */
internal fun mainScreenWallpaperWindow(
    logicalIndex: Int,
    sortedNames: List<String>,
    swipeDirection: Int = 0,
    extraNames: List<String> = emptyList(),
    includeNeighbours: Boolean = true,
): List<String> {
    val count = sortedNames.size
    if (count == 0) return emptyList()
    val current = logicalIndex.mod(count)
    if (!includeNeighbours) return listOf(sortedNames[current])
    val previous = sortedNames[(current - 1).mod(count)]
    val next = sortedNames[(current + 1).mod(count)]
    val neighbours = if (swipeDirection > 0) listOf(next, previous) else listOf(previous, next)
    return (listOf(sortedNames[current]) + neighbours + extraNames.filter { it in sortedNames })
        .distinct()
}

/** 1-based pages before and after [page], wrapping like the main-screen pager. */
internal fun adjacentMainScreenPages(page: Int, pageCount: Int): List<Int> {
    if (pageCount <= 1) return emptyList()
    val index = (page - 1).mod(pageCount)
    return listOf((index - 1).mod(pageCount) + 1, (index + 1).mod(pageCount) + 1).distinct()
}
