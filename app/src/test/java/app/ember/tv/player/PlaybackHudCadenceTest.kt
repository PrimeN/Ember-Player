package app.ember.tv.player

import android.view.Display
import app.ember.tv.R
import app.ember.tv.player.nuvio.FrameRateUtils
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class PlaybackHudCadenceTest {
    @Test fun cinemaCadenceDistinguishesPulldownFromEvenRepeats() {
        assertEquals(R.string.stats_cadence_pulldown, displayCadence(23.976f, 59.94f))
        assertEquals(R.string.stats_cadence_even, displayCadence(23.976f, 23.976f))
        assertEquals(R.string.stats_cadence_even, displayCadence(23.976f, 119.88f))
        assertEquals(R.string.stats_cadence_even, displayCadence(25f, 50f))
        assertEquals(R.string.stats_cadence_mismatch, displayCadence(25f, 60f))
        assertNull(displayCadence(Float.NaN, 60f))
    }
    @Test fun matchingPrefersEven120HzCadenceTo60HzPulldown() {
        fun mode(id: Int, hz: Float): Display.Mode = ReflectionHelpers.callConstructor(
            Display.Mode::class.java,
            ReflectionHelpers.ClassParameter.from(Int::class.javaPrimitiveType, id),
            ReflectionHelpers.ClassParameter.from(Int::class.javaPrimitiveType, 1920),
            ReflectionHelpers.ClassParameter.from(Int::class.javaPrimitiveType, 1080),
            ReflectionHelpers.ClassParameter.from(Float::class.javaPrimitiveType, hz),
        )
        val pulldown = mode(1, 59.94f)
        val highRefresh = mode(2, 119.88f)
        val native = mode(3, 23.976f)
        val multiple = FrameRateUtils.chooseBestModeForFrameRate(pulldown, listOf(pulldown, highRefresh), 23.976f)
        assertEquals(highRefresh, multiple.mode)
        assertEquals(FrameRateUtils.ModeMatchQuality.MULTIPLE, multiple.quality)
        val exact = FrameRateUtils.chooseBestModeForFrameRate(pulldown, listOf(pulldown, highRefresh, native), 23.976f)
        assertEquals(native, exact.mode)
    }
}
