package com.sudosilo.cliprig

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.exp

class BeatTest {
    private fun song(bpm: Double, first: Double): FloatArray {
        val beat = 60_000 / bpm
        val r = java.util.Random(3)
        return FloatArray(3000) { val t = it * 10.0 - first; val p = if (t < 0) 9e9 else t % beat; (0.02 * r.nextDouble() + 0.6 * exp(-p / 60)).toFloat() }
    }

    @Test fun findsTheBeat() {
        for ((bpm, first) in listOf(90.0 to 120.0, 120.0 to 300.0, 128.0 to 50.0, 140.0 to 210.0)) {
            val b = Beat.fromLevels(song(bpm, first))!!
            assertEquals("beat length at $bpm", 60_000 / bpm, b.beatMs, 1.0)
            val off = abs((b.firstMs - first) % b.beatMs).let { minOf(it, b.beatMs - it) }
            assertTrue("first beat at $bpm is off by $off", off < 35)
        }
    }

    @Test fun noiseHasNoBeat() {
        val r = java.util.Random(5)
        assertNull(Beat.fromLevels(FloatArray(3000) { (0.3 + 0.02 * r.nextDouble()).toFloat() }))
    }

    @Test fun cutsAndSongLineUp() {
        val b = Beat.Info(500.0, 120.0)
        assertEquals(3000L, Beat.fit(3000, b)); assertEquals(3000L, Beat.fit(3200, b))
        val s = Beat.align(0, 1900, b)
        assertEquals(120L, (s + 1900) % 500)
    }
}
