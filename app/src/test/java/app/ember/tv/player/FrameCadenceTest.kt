package app.ember.tv.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.roundToLong

class FrameCadenceTest {
    @Test fun distinguishesFractionalFilmFromWholeFilmCadence() {
        for (fps in listOf(24f / 1.001f, 24f, 25f)) {
            val sampler = FrameCadence()
            for (frame in 0 until 24) assertNull(sampler.sample((frame * 1_000_000.0 / fps).roundToLong()))
            assertEquals(fps, checkNotNull(sampler.sample((24 * 1_000_000.0 / fps).roundToLong())), .001f)
            assertNull(sampler.sample((25 * 1_000_000.0 / fps).roundToLong()))
        }
    }

    @Test fun samplesFreshCadenceAfterSeekAndIgnoresDuplicateFrames() {
        val sampler = FrameCadence()
        for (frame in 0 until 16) assertNull(sampler.sample(frame * 40_000L))
        for (frame in 0 until 24) {
            val at = 30_000_000L + frame * 40_000L
            assertNull(sampler.sample(at))
            assertNull(sampler.sample(at))
        }
        assertEquals(25f, checkNotNull(sampler.sample(30_960_000L)), .001f)
    }

    @Test fun waitsForHdmiAudioWithAnUpperTimeLimit() {
        assertFalse(DisplaySettle.settled(1_900, 1))
        assertFalse(DisplaySettle.settled(2_000, 0))
        assertTrue(DisplaySettle.settled(2_000, 1))
        assertTrue(DisplaySettle.settled(2_000, null))
        assertTrue(DisplaySettle.settled(5_000, 0))
    }
}
