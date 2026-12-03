package app.ember.player

import android.content.res.Resources
import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.ui.graphics.vector.ImageVector
import app.ember.tv.R

internal data class PlayerSettingSection(
    val id: String, val category: String, @StringRes val title: Int, @StringRes val summary: Int,
    val icon: ImageVector, val advanced: Boolean = false, @StringRes val keywords: Int = summary,
) {
    fun matches(query: String, resources: Resources): Boolean {
        val locale = resources.configuration.locales[0]
        val words = query.trim().lowercase(locale).split(Regex("\\s+")).filter(String::isNotBlank)
        val text = listOf(title, summary, keywords).distinct().joinToString(" ", transform = resources::getString).lowercase(locale)
        return words.all { it in text }
    }
}

internal const val AdvancedSettingsKey = "advanced"

internal val PlayerSettingSection.opensPage get() = id == "legal" || id == "updates"

internal object PlayerSettingsIndex {
    val sections = listOf(
        PlayerSettingSection("playback", "playback", R.string.player_settings_controls_title, R.string.player_settings_controls_summary, Icons.Outlined.PlayCircle,
            keywords = R.string.ui_player_interface_glass_ember_basic_streaming_controls_engine_resume),
        PlayerSettingSection("playback_behavior", "playback", R.string.player_settings_behavior_title, R.string.player_settings_behavior_summary, Icons.Outlined.PictureInPictureAlt),
        PlayerSettingSection("sleep", "playback", R.string.ui_sleep_timer, R.string.player_settings_sleep_summary, Icons.Outlined.Timer,
            keywords = R.string.ui_sleep_timer_stop_after_end_item),
        PlayerSettingSection("touch", "playback", R.string.ui_touch_and_rotation, R.string.player_settings_touch_summary, Icons.Outlined.TouchApp,
            advanced = true, keywords = R.string.ui_gestures_rotation_double_tap_brightness_volume_pinch_zoom_temporary),
        PlayerSettingSection("playback_tuning", "playback", R.string.player_settings_playback_tuning_title, R.string.player_settings_playback_tuning_summary, Icons.Outlined.Speed, advanced = true),
        PlayerSettingSection("enhancement", "picture", R.string.ui_picture_enhancement, R.string.player_settings_enhancement_summary, Icons.Outlined.AutoAwesome),
        PlayerSettingSection("hdr", "picture", R.string.ui_hdr_output, R.string.player_settings_hdr_summary, Icons.Outlined.Brightness6,
            keywords = R.string.ui_hdr_sdr_tone_mapping_gamut_peak_scene_analysis_renderer),
        PlayerSettingSection("display", "picture", R.string.player_settings_display_title, R.string.player_settings_display_summary, Icons.Outlined.Tv),
        PlayerSettingSection("profiles", "picture", R.string.ui_saved_picture_shader_profiles, R.string.player_settings_profiles_summary, Icons.Outlined.Bookmarks,
            keywords = R.string.ui_saved_picture_shader_profile_name_save_delete),
        PlayerSettingSection("picture_tuning", "picture", R.string.player_settings_picture_tuning_title, R.string.player_settings_picture_tuning_summary, Icons.Outlined.Tune,
            advanced = true, keywords = R.string.ui_gpu_upscaling_fast_shader_brightness_contrast_saturation_gamma_hue),
        PlayerSettingSection("decoding", "picture", R.string.ui_video_decoding, R.string.player_settings_decoding_summary, Icons.Outlined.Memory, advanced = true),
        PlayerSettingSection("audio", "audio", R.string.player_settings_listening_title, R.string.player_settings_listening_summary, Icons.Outlined.Headphones),
        PlayerSettingSection("audio_output", "audio", R.string.player_settings_audio_output_title, R.string.player_settings_audio_output_summary, Icons.Outlined.Speaker),
        PlayerSettingSection("audio_sync", "audio", R.string.player_settings_audio_sync_title, R.string.player_settings_audio_sync_summary, Icons.Outlined.Sync),
        PlayerSettingSection("audio_effects", "audio", R.string.player_settings_audio_effects_title, R.string.player_settings_audio_effects_summary, Icons.Outlined.Equalizer, advanced = true),
        PlayerSettingSection("audio_decoding", "audio", R.string.ui_audio_decoding, R.string.player_settings_audio_decoding_summary, Icons.Outlined.Memory, advanced = true),
        PlayerSettingSection("subtitles", "subtitles", R.string.player_settings_subtitle_defaults_title, R.string.player_settings_subtitle_defaults_summary, Icons.Outlined.Subtitles,
            keywords = R.string.ui_captions_subtitles_language_size_background_authored_system_translate_translation),
        PlayerSettingSection("subtitle_assistance", "subtitles", R.string.player_settings_subtitle_assistance_title, R.string.player_settings_subtitle_assistance_summary, Icons.Outlined.Translate),
        PlayerSettingSection("subtitle_style", "subtitles", R.string.player_settings_subtitle_style_title, R.string.player_settings_subtitle_style_summary, Icons.Outlined.FormatSize, advanced = true),
        PlayerSettingSection("network_previews", "network", R.string.player_settings_network_previews_title, R.string.player_settings_network_previews_summary, Icons.Outlined.Image),
        PlayerSettingSection("cache", "network", R.string.ui_cache, R.string.player_settings_cache_summary, Icons.Outlined.Storage,
            keywords = R.string.ui_cache_management_disposable_clear_image_artwork_thumbnails_temporary_data),
        PlayerSettingSection("network", "network", R.string.ui_network_and_buffering, R.string.player_settings_network_tuning_summary, Icons.Outlined.Wifi,
            advanced = true, keywords = R.string.ui_connect_connection_timeout_read_forward_rewind_memory_custom_buffering),
        PlayerSettingSection("appearance", "appearance", R.string.player_settings_theme_title, R.string.player_settings_theme_summary, Icons.Outlined.Palette,
            keywords = R.string.ui_appearance_performance_colors_colours_display_mode_ember_charcoal_android),
        PlayerSettingSection("performance", "appearance", R.string.ui_performance, R.string.player_settings_performance_summary, Icons.Outlined.Speed),
        PlayerSettingSection("privacy", "privacy", PlayerUiLabels.PRIVATE_MEDIA, R.string.player_settings_privacy_summary, Icons.Outlined.Lock,
            keywords = R.string.ui_privacy_pin_create_change_remove_protection_private_media_hidden),
        PlayerSettingSection("backups", "privacy", R.string.ui_backups, R.string.player_settings_backups_summary, Icons.Outlined.Backup,
            keywords = R.string.ui_backup_export_import_restore_password_encrypted_settings),
        PlayerSettingSection("about", "about", R.string.ui_about, R.string.player_settings_about_summary, Icons.Outlined.Info),
        PlayerSettingSection("legal", "about", R.string.player_settings_legal_title, R.string.player_settings_legal_summary, Icons.Outlined.Gavel),
        PlayerSettingSection("updates", "about", R.string.player_updates_title, R.string.player_settings_updates_summary, Icons.Outlined.SystemUpdate,
            keywords = R.string.player_updates_search),
    )

    fun search(query: String, resources: Resources, includeAdvanced: Boolean = true) =
        sections.filter { (includeAdvanced || !it.advanced) && it.matches(query, resources) }
}
