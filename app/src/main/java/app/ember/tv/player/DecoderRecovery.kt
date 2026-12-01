package app.ember.tv.player

/** Automatic choices belong to one item; explicit session choices are kept separately. */
internal class DecoderRecovery {
    private val triedRoutes = linkedSetOf<PlaybackRoute>()

    fun reset() = triedRoutes.clear()

    fun attempt(route: PlaybackRoute, manual: Boolean = false): Boolean {
        val firstAttempt = triedRoutes.size < 12 && triedRoutes.add(route)
        return manual || firstAttempt
    }
}
object DolbyVisionPolicy {
    /** Launcher #498: an unlabelled DV8 container can leave colour detection to HEVC. */
    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    internal fun hdr10Base(format: androidx.media3.common.Format): Boolean {
        val labels = format.colorInfo
        val hdr10 = labels == null || (labels.hdrStaticInfo != null &&
            labels.colorTransfer == androidx.media3.common.C.COLOR_TRANSFER_ST2084 &&
            labels.colorSpace == androidx.media3.common.C.COLOR_SPACE_BT2020)
        return hdr10Base(format.codecs, hdr10)
    }

    /** DV5 has no HDR10 base. Explicitly labelled DV8 needs HDR10-compatible colour. */
    fun hdr10Base(codecs: String?, hdr10Static: Boolean): Boolean {
        val profile=Regex("(?i)(?:dvhe|dvh1)\\.(\\d{2})\\.").find(codecs.orEmpty())?.groupValues?.get(1)?.toIntOrNull()
        return profile==7 || profile==8 && hdr10Static
    }
}
