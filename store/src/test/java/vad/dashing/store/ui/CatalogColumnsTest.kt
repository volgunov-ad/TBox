package vad.dashing.store.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class CatalogColumnsTest {
    @Test
    fun oneColumnBelowThreshold() {
        assertEquals(1, catalogColumnCount(839))
        assertEquals(1, catalogColumnCount(411))
    }

    @Test
    fun twoColumnsAtAndAboveThreshold() {
        assertEquals(2, catalogColumnCount(CATALOG_TWO_COLUMN_MIN_WIDTH_DP))
        assertEquals(2, catalogColumnCount(1100))
        assertEquals(2, catalogColumnCount(1327))
        assertEquals(2, catalogColumnCount(1920))
    }
}
