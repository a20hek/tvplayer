package app.mpvnova.player.playback

import android.media.AudioFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PassThroughTest {
    private fun accepted(advertised: Set<Int>, asks: (Int) -> Boolean) =
        Codec.entries.filter { canPassThrough(it, travels = true, advertised, asks) }

    @Test
    fun aReceiverThatListsItsCodecsIsBelieved() {
        val lists = setOf(AudioFormat.ENCODING_PCM_16BIT, AudioFormat.ENCODING_AC3, AudioFormat.ENCODING_E_AC3_JOC)
        assertEquals(listOf(Codec.AC3, Codec.EAC3), accepted(lists) { true })
    }

    @Test
    fun aReceiverThatListsNothingUsefulIsAskedForEach() {
        val plain = setOf(AudioFormat.ENCODING_PCM_16BIT)
        assertEquals(listOf(Codec.DTS), accepted(plain) { it == AudioFormat.ENCODING_DTS })
        assertEquals(emptyList<Codec>(), accepted(emptySet()) { false })
    }

    @Test
    fun nothingIsSentThatCantTravel() {
        assertFalse(canPassThrough(Codec.TRUEHD, travels = false, setOf(AudioFormat.ENCODING_DOLBY_TRUEHD)) { true })
        assertTrue(canPassThrough(Codec.TRUEHD, travels = true, setOf(AudioFormat.ENCODING_DOLBY_TRUEHD)) { false })
    }
}
