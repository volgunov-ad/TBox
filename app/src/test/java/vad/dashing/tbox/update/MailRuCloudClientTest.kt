package vad.dashing.tbox.update

import org.junit.Assert.assertEquals
import org.junit.Test
import vad.dashing.tbox.mailru.MailRuCloudClient

class MailRuCloudClientTest {
    @Test
    fun toWeblinkPath_joinsDiskPath() {
        val client = MailRuCloudClient("o49B/3BR5ZvGXA")
        assertEquals(
            "o49B/3BR5ZvGXA/release/apps/tbox-monitor/version.json",
            client.toWeblinkPath("/release/apps/tbox-monitor/version.json"),
        )
        assertEquals(
            "o49B/3BR5ZvGXA/dev/apps/tbox-monitor/app.apk",
            client.toWeblinkPath("dev/apps/tbox-monitor/app.apk"),
        )
        assertEquals(
            "o49B/3BR5ZvGXA",
            client.toWeblinkPath("/"),
        )
    }
}
