package app.ember.tv.player

import android.app.ActivityManager
import android.content.Context
import app.ember.tv.player.nuvio.BufferSizing

/** Native buffers share the RAM budget with video decoding and the rest of the app. */
object PlaybackBuffer {
    private const val MIB = 1024L * 1024

    internal fun limitMiB(ramBytes: Long, lowRam: Boolean): Int {
        if (ramBytes <= 0) return if (lowRam) 24 else 64
        val supported = if (ramBytes < 256 * MIB) {
            (ramBytes / (4 * MIB)).coerceIn(16, 64).toInt()
        } else BufferSizing.autoBufferMbForRam(ramBytes)
        return if (lowRam) supported.coerceAtMost(64) else supported
    }

    fun bytes(preset: String, ramBytes: Long, lowRam: Boolean): Int {
        val requested = when (preset) { "normal" -> 64; "huge" -> 400; else -> 200 }
        return (minOf(requested, limitMiB(ramBytes, lowRam)) * MIB).toInt()
    }

    internal fun deviceRam(context: Context): Pair<Long, Boolean> {
        val manager = context.getSystemService(ActivityManager::class.java)
        val memory = ActivityManager.MemoryInfo()
        manager?.getMemoryInfo(memory)
        return memory.totalMem to (manager?.isLowRamDevice == true)
    }
}
