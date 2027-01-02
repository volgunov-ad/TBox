package vad.dashing.tbox

import org.junit.Assert.assertEquals
import org.junit.Test

class MainScreenWallpaperWindowTest {

    private val names = listOf("a", "b", "c", "d", "e")

    @Test
    fun window_holdsShownWallpaperAndNeighboursOnly() {
        assertEquals(listOf("a", "e", "b"), mainScreenWallpaperWindow(0, names))
        assertEquals(listOf("c", "d", "b"), mainScreenWallpaperWindow(2, names, swipeDirection = 1))
    }

    @Test
    fun window_addsAdjacentPageWallpapersWithoutDuplicates() {
        assertEquals(
            listOf("a", "e", "b", "d"),
            mainScreenWallpaperWindow(0, names, extraNames = listOf("b", "d", "missing")),
        )
    }

    @Test
    fun window_handlesShortFolders() {
        assertEquals(emptyList<String>(), mainScreenWallpaperWindow(0, emptyList()))
        assertEquals(listOf("a"), mainScreenWallpaperWindow(0, listOf("a")))
        assertEquals(listOf("b", "a"), mainScreenWallpaperWindow(1, listOf("a", "b")))
    }

    @Test
    fun adjacentPages_wrapAround() {
        assertEquals(emptyList<Int>(), adjacentMainScreenPages(1, 1))
        assertEquals(listOf(2), adjacentMainScreenPages(1, 2))
        assertEquals(listOf(4, 2), adjacentMainScreenPages(1, 4))
    }
}
