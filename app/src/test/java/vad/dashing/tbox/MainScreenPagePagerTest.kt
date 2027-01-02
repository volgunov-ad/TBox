package vad.dashing.tbox

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MainScreenPagePagerTest {

    @Test
    fun pageCount_wrapsOnlyWhenMultiple() {
        assertEquals(1, mainScreenPagePagerPageCount(1))
        assertEquals(4, mainScreenPagePagerPageCount(2))
        assertEquals(5, mainScreenPagePagerPageCount(3))
        assertEquals(7, mainScreenPagePagerPageCount(5))
        assertEquals(1, mainScreenPagePagerPageCount(0))
        assertEquals(7, mainScreenPagePagerPageCount(99))
    }

    @Test
    fun pagerPageForLogical_offsetsWhenMultiple() {
        assertEquals(0, mainScreenPagePagerPageForLogicalPage(1, 1))
        assertEquals(1, mainScreenPagePagerPageForLogicalPage(1, 3))
        assertEquals(2, mainScreenPagePagerPageForLogicalPage(2, 3))
        assertEquals(3, mainScreenPagePagerPageForLogicalPage(3, 3))
        assertEquals(3, mainScreenPagePagerPageForLogicalPage(9, 3))
        assertEquals(1, mainScreenPagePagerPageForLogicalPage(0, 3))
    }

    @Test
    fun logicalFromPager_mapsDupesAndMiddle() {
        assertEquals(1, logicalPageFromMainScreenPagePagerPage(0, 1))
        assertNull(logicalPageFromMainScreenPagePagerPage(1, 1))
        assertEquals(3, logicalPageFromMainScreenPagePagerPage(0, 3))
        assertEquals(1, logicalPageFromMainScreenPagePagerPage(1, 3))
        assertEquals(2, logicalPageFromMainScreenPagePagerPage(2, 3))
        assertEquals(3, logicalPageFromMainScreenPagePagerPage(3, 3))
        assertEquals(1, logicalPageFromMainScreenPagePagerPage(4, 3))
        assertNull(logicalPageFromMainScreenPagePagerPage(5, 3))
    }
}
