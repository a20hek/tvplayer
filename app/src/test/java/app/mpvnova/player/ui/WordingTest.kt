package app.mpvnova.player.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class WordingTest {
    @Test
    fun writesTimes() {
        for ((ms, text) in listOf(-5_000L to "0:00", 9_000L to "0:09", 65_999L to "1:05", 3_753_000L to "1:02:33"))
            assertEquals(text, clock(ms))
        for ((ms, text) in listOf(0L to "1m", 1_440_000L to "24m", 3_600_000L to "1h", 5_070_000L to "1h 25m"))
            assertEquals(text, minutes(ms))
    }

    @Test
    fun writesDelaysWithTheirSign() {
        assertEquals(listOf("+0.3 s", "−1.5 s", "0.0 s"), listOf(0.3, -1.5, 0.0).map { signed(it, 1, "s") })
    }
}
