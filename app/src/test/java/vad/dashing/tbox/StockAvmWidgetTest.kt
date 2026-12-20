package vad.dashing.tbox

import org.junit.Assert.assertEquals
import org.junit.Test

class StockAvmWidgetTest {
    @Test
    fun installedPackageWinsOverCanMode() {
        assertEquals(
            StockAvmTarget.A10,
            resolveStockAvmTarget(
                a10Installed = true,
                a9Installed = false,
                mode = HeadUnitCanMode.Android9MbCan,
            ),
        )
        assertEquals(
            StockAvmTarget.A9,
            resolveStockAvmTarget(
                a10Installed = false,
                a9Installed = true,
                mode = HeadUnitCanMode.Android10Vhal,
            ),
        )
    }

    @Test
    fun missingPackagesFallBackToCanMode() {
        assertEquals(
            StockAvmTarget.A10,
            resolveStockAvmTarget(
                a10Installed = false,
                a9Installed = false,
                mode = HeadUnitCanMode.Android10Vhal,
            ),
        )
        assertEquals(
            StockAvmTarget.A9,
            resolveStockAvmTarget(
                a10Installed = false,
                a9Installed = false,
                mode = HeadUnitCanMode.Android9MbCan,
            ),
        )
    }
}
