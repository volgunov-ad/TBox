package vad.dashing.voice

import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class VoiceIntentsTest {
    @Test
    fun listenSource_readsListenActionOnly() {
        val listen = Intent(VoiceIntents.ACTION_LISTEN)
            .putExtra(VoiceIntents.EXTRA_SOURCE, VoiceIntents.SOURCE_HARD_KEY)
        assertEquals(VoiceIntents.SOURCE_HARD_KEY, VoiceIntents.listenSource(listen))

        val blank = Intent(VoiceIntents.ACTION_LISTEN)
        assertEquals(VoiceIntents.SOURCE_UI, VoiceIntents.listenSource(blank))

        val other = Intent(Intent.ACTION_MAIN)
            .putExtra(VoiceIntents.EXTRA_SOURCE, VoiceIntents.SOURCE_HARD_KEY)
        assertNull(VoiceIntents.listenSource(other))
        assertNull(VoiceIntents.listenSource(null))
    }
}
