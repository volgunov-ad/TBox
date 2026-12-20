package vad.dashing.tbox.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DashboardHttpRequestWidgetLayoutTest {

    @Test
    fun httpRequestWidgetShowsTitleOnly_whenIconMissingAndTitleOn() {
        assertTrue(httpRequestWidgetShowsTitleOnly(hasIcon = false, showTitle = true))
    }

    @Test
    fun httpRequestWidgetShowsTitleOnly_showsQuestionMarkWhenIconMissingAndTitleOff() {
        assertFalse(httpRequestWidgetShowsTitleOnly(hasIcon = false, showTitle = false))
    }

    @Test
    fun httpRequestWidgetShowsTitleOnly_keepsTitleAndIconWhenIconPresent() {
        assertFalse(httpRequestWidgetShowsTitleOnly(hasIcon = true, showTitle = true))
        assertFalse(httpRequestWidgetShowsTitleOnly(hasIcon = true, showTitle = false))
    }
}
