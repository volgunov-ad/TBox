package vad.dashing.tbox.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DashboardHttpRequestWidgetLayoutTest {

    @Test
    fun httpRequestWidgetShowsTitleOnly_whenIconMissing() {
        assertTrue(httpRequestWidgetShowsTitleOnly(hasIcon = false))
    }

    @Test
    fun httpRequestWidgetShowsTitleOnly_keepsTitleAndIconWhenIconPresent() {
        assertFalse(httpRequestWidgetShowsTitleOnly(hasIcon = true))
    }
}
