package vad.dashing.store.disk

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import vad.dashing.tbox.mailru.MailRuCloudClient

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class MailRuCloudClientTest {

    @Test
    fun toWeblinkPath_joinsDiskPath() {
        val client = MailRuCloudClient("o49B/3BR5ZvGXA")
        assertEquals(
            "o49B/3BR5ZvGXA/release/apps/catalog.json",
            client.toWeblinkPath("/release/apps/catalog.json"),
        )
        assertEquals(
            "o49B/3BR5ZvGXA/dev/apps/mqtt/icon.png",
            client.toWeblinkPath("dev/apps/mqtt/icon.png"),
        )
        assertEquals(
            "o49B/3BR5ZvGXA",
            client.toWeblinkPath("/"),
        )
    }

    @Test
    fun cloudSource_defaultsToAuto() {
        assertEquals(CloudSource.AUTO, CloudSource.fromStorageValue(null))
        assertEquals(CloudSource.MAILRU, CloudSource.fromStorageValue("mailru"))
        assertEquals(CloudSource.YANDEX, CloudSource.fromStorageValue("yandex"))
    }
}
