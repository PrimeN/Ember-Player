package app.ember.player

import app.ember.tv.R

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.tv.material3.Icon
import androidx.tv.material3.LocalContentColor
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import app.ember.tv.data.*
import app.ember.tv.player.*
import app.ember.tv.ui.*
import kotlinx.coroutines.*

class PlayerSettingsActivity:ComponentActivity() {
    internal val updates by lazy { androidx.lifecycle.ViewModelProvider(this)[PlayerUpdatesViewModel::class.java] }
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(window,false)
        setContent {
            val prefs=remember {Prefs(this)}
            var revision by remember {mutableIntStateOf(0)}
            val config=remember(revision){prefs.playbackConfig}
            val subtitles=remember(revision){prefs.subtitleConfig}
            val scope=rememberCoroutineScope()
            fun update(change:(PlaybackConfig)->PlaybackConfig){prefs.playbackConfig=change(prefs.playbackConfig);revision++}
            fun captions(change:(SubtitleConfig)->SubtitleConfig){prefs.subtitleConfig=change(prefs.subtitleConfig);revision++}
            PlayerTheme(prefs) {
                val unlocked by PrivateMedia.unlocked.collectAsState()
                val privacy by PrivateMedia.state.collectAsState()
                SideEffect {if(PrivateMedia.enabled)window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE) else window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)}
                if((privacy.pin.isNotEmpty()||PrivateMedia.enabled)&&!unlocked)PrivatePinPrompt({finish()},{ })
                else PlayerSettingsBrowser({finish()}) {id->SettingsContent(id,prefs,config,subtitles,::update,::captions,{revision++},scope)}
            }
        }
    }
}

@Composable
private fun PlayerSettingsActivity.SettingsContent(id:String,prefs:Prefs,config:PlaybackConfig,subtitles:SubtitleConfig,
    update:((PlaybackConfig)->PlaybackConfig)->Unit,captions:((SubtitleConfig)->SubtitleConfig)->Unit,refresh:()->Unit,scope:CoroutineScope) {
    val uiResources=androidx.compose.ui.platform.LocalResources.current

    when(id) {
        "playback"->PlayerSection(uiResources.getString(R.string.player_settings_controls_title)) {
            PlayerLayoutChoices(PlayerInterfaces.resolve(config, "modern")) { value -> update { it.copy(playerInterface = value) } }
            PlayerChoice(uiResources.getString(R.string.ui_playback_engine),listOf("auto" to uiResources.getString(R.string.ui_automatic),"standard" to uiResources.getString(R.string.ui_standard),"compatibility" to uiResources.getString(R.string.ui_compatibility)),config.engine){v->update {it.copy(engine=v)}}
            Text(uiResources.getString(R.string.ui_playback_core_note),color=Mute,style=androidx.tv.material3.MaterialTheme.typography.bodySmall)
            PlayerChoice(uiResources.getString(R.string.ui_resume),listOf("ask" to uiResources.getString(R.string.ui_ask),"resume" to uiResources.getString(R.string.ui_resume_automatically),"start" to uiResources.getString(R.string.ui_start_over)),config.resume){v->update {it.copy(resume=v)}}
            PlayerChoice(uiResources.getString(R.string.ui_seeking),listOf("precise" to uiResources.getString(R.string.ui_precise),"fast" to uiResources.getString(R.string.ui_fast_keyframes)),config.seekMode){v->update {it.copy(seekMode=v)}}
        }
        "playback_tuning"->PlayerSection(uiResources.getString(R.string.player_settings_playback_tuning_title)) {
            SwitchChip(uiResources.getString(R.string.ui_seek_thumbnails), config.seekThumbnails) {
                update { it.copy(seekThumbnails = !it.seekThumbnails) }
            }
            if (config.seekThumbnails) {
                SwitchChip(uiResources.getString(R.string.ui_seek_thumbnails_uhd_hdr), config.seekThumbnailsUhdHdr) {
                    update { it.copy(seekThumbnailsUhdHdr = !it.seekThumbnailsUhdHdr) }
                }
            }
            PlayerChoice(uiResources.getString(R.string.ui_buffer),listOf("normal" to uiResources.getString(R.string.ui_normal),"large" to uiResources.getString(R.string.ui_large),"huge" to uiResources.getString(R.string.ui_huge)),config.buffer){v->update {it.copy(buffer=v,stream=it.stream.copy(custom=false))}}
            SwitchChip(uiResources.getString(R.string.ui_remember_working_decoders),config.rememberDecoderChoices){update {it.copy(rememberDecoderChoices=!it.rememberDecoderChoices)}}
            PlayerAction(uiResources.getString(R.string.ui_reset_decoder_memory)){DecoderHealth.clear(this@SettingsContent)}
        }
        "playback_behavior"->PlayerSection(uiResources.getString(R.string.player_settings_behavior_title)) {
            SwitchChip(uiResources.getString(R.string.ui_picture_in_picture),config.pip){update {it.copy(pip=!it.pip)}}
            SwitchChip(uiResources.getString(R.string.ui_background_audio),config.backgroundAudio){update {it.copy(backgroundAudio=!it.backgroundAudio)}}
            Text(uiResources.getString(R.string.ui_keep_sound_playing_when_the_screen_is_off_or),color=Mute,style=androidx.tv.material3.MaterialTheme.typography.bodySmall)
            SwitchChip(uiResources.getString(R.string.ui_ask_before_leaving_playback),config.confirmExit){update {it.copy(confirmExit=!it.confirmExit)}}
            PlayerChoice(uiResources.getString(R.string.ui_skip_markers),listOf("button" to uiResources.getString(R.string.ui_show_skip_button),"auto" to uiResources.getString(R.string.ui_skip_automatically),"off" to uiResources.getString(R.string.ui_off)),config.skipIntro){v->update {it.copy(skipIntro=v)}}
        }
        "network_previews"->PlayerSection(uiResources.getString(R.string.player_settings_network_previews_title)) {
            SwitchChip(uiResources.getString(R.string.ui_network_media_previews),prefs.networkMediaPreviews){prefs.networkMediaPreviews=!prefs.networkMediaPreviews;refresh()}
            Text(uiResources.getString(R.string.ui_network_media_previews_help),color=Mute,style=androidx.tv.material3.MaterialTheme.typography.bodySmall)
        }
        "network"->PlayerSection(uiResources.getString(R.string.ui_network_and_buffering)) {
            StreamSettings(config){value->update {value}}
        }
        "sleep"->PlayerSection(uiResources.getString(R.string.ui_sleep_timer)) {
            SleepTimerSettings()
        }
        "enhancement"->PlayerSection(uiResources.getString(R.string.ui_picture_enhancement)) {
            val picture=config.picture
            SwitchChip(uiResources.getString(R.string.ui_picture_enhancement),picture.enabled){update {it.copy(picture=it.picture.copy(enabled=!it.picture.enabled))}}
            Text(uiResources.getString(R.string.ui_enabled_by_default_gpu_processing_uses_more_power_turn),color=Mute,style=androidx.tv.material3.MaterialTheme.typography.bodySmall)
            PlayerChoice(uiResources.getString(R.string.ui_picture_preset),PictureEnhancement.presets.mapIndexed {i,v->i.toString() to uiResources.getString(v)},PictureEnhancement.presetIndex(picture).takeIf {it>=0}?.toString() ?: uiResources.getString(R.string.ui_custom)){v->update {it.copy(picture=PictureEnhancement.preset(v.toInt(),it.picture))}}
        }
        "picture_tuning"->PlayerSection(uiResources.getString(R.string.player_settings_picture_tuning_title)) {
            val picture = config.picture
            SwitchChip(uiResources.getString(R.string.ui_gpu_upscaling),picture.upscaling){update {it.copy(picture=it.picture.copy(upscaling=!it.picture.upscaling))}}
            SwitchChip(uiResources.getString(R.string.ui_fast_upscaling_shader),picture.shader){update {it.copy(picture=it.picture.copy(shader=!it.picture.shader))}}
            Text(uiResources.getString(R.string.ui_standard_uses_lanczos_when_enlarging_video_compatibility_can_also),color=Mute,style=androidx.tv.material3.MaterialTheme.typography.bodySmall)
            pictureAdjustments.forEach {adjustment->
                PlayerChoice(uiResources.getString(adjustment.label),adjustment.values(picture).map {it.toString() to it.toString()},adjustment.read(picture.normalized()).toString()){v->
                    update {it.copy(picture=adjustment.write(it.picture,v.toInt()).normalized())}
                }
            }
            PlayerAction(uiResources.getString(R.string.ui_reset_picture_adjustments)){update {it.copy(picture=it.picture.copy(brightness=0,contrast=0,saturation=0,gamma=0,hue=0,sharpness=0))}}
        }
        "profiles"->PlayerSection(uiResources.getString(R.string.ui_saved_picture_shader_profiles)) {
            PictureProfileSettings(config){value->update {value}}
        }
        "hdr"->PlayerSection(uiResources.getString(R.string.ui_hdr_output)) {
            HdrOutputSettings(config.hdrOutput){value->update {it.copy(hdrOutput=value)}}
        }
        "decoding"->PlayerSection(uiResources.getString(R.string.ui_video_decoding)) {
            PlayerChoice(uiResources.getString(R.string.ui_compatibility_renderer),RendererPolicy.choices,RendererPolicy.normalized(config.renderer)){v->update {it.copy(renderer=v)}}
            Text(uiResources.getString(R.string.ui_mpv_renderer_auto_note),color=Mute,style=androidx.tv.material3.MaterialTheme.typography.bodySmall)
            PlayerChoice(uiResources.getString(R.string.ui_software_video),listOf("fallback" to uiResources.getString(R.string.ui_when_needed),"off" to uiResources.getString(R.string.ui_device_decoders_only),"always" to uiResources.getString(R.string.ui_always_software)),config.ffmpegVideo){v->update {it.copy(ffmpegVideo=v)}}
            Text(uiResources.getString(R.string.ui_software_video_engine_note),color=Mute,style=androidx.tv.material3.MaterialTheme.typography.bodySmall)
            PlayerChoice(uiResources.getString(R.string.ui_compatibility_decoder_profile),NativeDecoderProfile.choices,NativeDecoderProfile.normalized(config.compatibilityDecoder)){v->update {it.copy(compatibilityDecoder=v)}}
            SwitchChip(uiResources.getString(R.string.ui_automatic_hi10p_fallback),config.hi10pFallback){update {it.copy(hi10pFallback=!it.hi10pFallback)}}
            Text(uiResources.getString(R.string.ui_compatibility_only_automatic_detects_nvidia_shield_10_bit_h),color=Mute,style=androidx.tv.material3.MaterialTheme.typography.bodySmall)
            PlayerChoice(uiResources.getString(R.string.ui_deinterlacing),listOf("off" to uiResources.getString(R.string.ui_off),"auto" to uiResources.getString(R.string.ui_automatic),"always" to uiResources.getString(R.string.ui_always)),config.deinterlacing){v->update {it.copy(deinterlacing=v)}}
            Text(uiResources.getString(R.string.ui_deinterlace_engine_note),color=Mute,style=androidx.tv.material3.MaterialTheme.typography.bodySmall)
        }
        "display"->PlayerSection(uiResources.getString(R.string.player_settings_display_title)) {
            PlayerChoice(uiResources.getString(R.string.ui_frame_rate_matching),listOf("off" to uiResources.getString(R.string.ui_off),"seamless" to uiResources.getString(R.string.ui_seamless_only),"always" to uiResources.getString(R.string.ui_match_video)),config.frameRate){v->update {it.copy(frameRate=v)}}
            SwitchChip(uiResources.getString(R.string.ui_match_video_resolution),config.matchResolution){update {it.copy(matchResolution=!it.matchResolution)}}
            PlayerChoice(uiResources.getString(R.string.ui_dolby_vision),listOf("auto" to uiResources.getString(R.string.ui_automatic),"always" to uiResources.getString(R.string.ui_use_dolby_vision),"hdr10" to uiResources.getString(R.string.ui_hdr10_base_layer_when_available)),config.dolbyVision){v->update {it.copy(dolbyVision=v)}}
            Text(uiResources.getString(R.string.ui_dolby_engine_note),color=Mute,style=androidx.tv.material3.MaterialTheme.typography.bodySmall)

        }
        "touch"->PlayerSection(uiResources.getString(R.string.ui_touch_and_rotation)) {
            Text(uiResources.getString(R.string.ui_touch_gestures_apply_on_phones_and_tablets_remote_navigation),color=Mute,style=androidx.tv.material3.MaterialTheme.typography.bodySmall)
            SwitchChip(uiResources.getString(R.string.ui_touch_gestures),config.touch.enabled){update {it.copy(touch=it.touch.copy(enabled=!it.touch.enabled))}}
            PlayerChoice(uiResources.getString(R.string.ui_double_tap_seek),listOf("5" to uiResources.getString(R.string.ui_5_seconds),"10" to uiResources.getString(R.string.ui_10_seconds),"15" to uiResources.getString(R.string.ui_15_seconds),"30" to uiResources.getString(R.string.ui_30_seconds),"60" to uiResources.getString(R.string.ui_60_seconds)),config.touch.seekSeconds.toString()){v->update {it.copy(touch=it.touch.copy(seekSeconds=v.toInt()))}}
            PlayerChoice(uiResources.getString(R.string.ui_left_double_tap),TouchActions.options,config.touch.leftDoubleTap){v->update {it.copy(touch=it.touch.copy(leftDoubleTap=v))}}
            PlayerChoice(uiResources.getString(R.string.ui_center_double_tap),TouchActions.options,config.touch.centerDoubleTap){v->update {it.copy(touch=it.touch.copy(centerDoubleTap=v))}}
            PlayerChoice(uiResources.getString(R.string.ui_right_double_tap),TouchActions.options,config.touch.rightDoubleTap){v->update {it.copy(touch=it.touch.copy(rightDoubleTap=v))}}
            PlayerChoice(uiResources.getString(R.string.ui_edge_tap_region),listOf(20,25,30,35,40,45).map {it.toString() to uiResources.getString(R.string.ui_each_side ,it.toString())},config.touch.seekAreaPercent.toString()){v->update {it.copy(touch=it.touch.copy(seekAreaPercent=v.toInt()))}}
            SwitchChip(uiResources.getString(R.string.ui_horizontal_swipe_to_seek),config.touch.horizontalSeek){update {it.copy(touch=it.touch.copy(horizontalSeek=!it.touch.horizontalSeek))}}
            SwitchChip(uiResources.getString(R.string.ui_swap_brightness_and_volume_sides),config.touch.swapBrightnessVolume){update {it.copy(touch=it.touch.copy(swapBrightnessVolume=!it.touch.swapBrightnessVolume))}}
            SwitchChip(uiResources.getString(R.string.ui_volume_swipe),config.touch.volumeSwipe){update {it.copy(touch=it.touch.copy(volumeSwipe=!it.touch.volumeSwipe))}}
            SwitchChip(uiResources.getString(R.string.ui_brightness_swipe),config.touch.brightnessSwipe){update {it.copy(touch=it.touch.copy(brightnessSwipe=!it.touch.brightnessSwipe))}}
            SwitchChip(uiResources.getString(R.string.ui_pinch_to_zoom),config.touch.pinchZoom){update {it.copy(touch=it.touch.copy(pinchZoom=!it.touch.pinchZoom))}}
            SwitchChip(uiResources.getString(R.string.ui_hold_video_for_temporary_speed),config.touch.holdToSpeed){update {it.copy(touch=it.touch.copy(holdToSpeed=!it.touch.holdToSpeed))}}
            PlayerChoice(uiResources.getString(R.string.ui_temporary_hold_speed),listOf("1.25" to "1.25×","1.5" to "1.5×","2.0" to "2×","3.0" to "3×","4.0" to "4×"),config.touch.holdSpeed.toString()){v->update {it.copy(touch=it.touch.copy(holdSpeed=v.toFloat()))}}
            SwitchChip(uiResources.getString(R.string.ui_subtitle_touch_gestures),config.touch.subtitleGestures){update {it.copy(touch=it.touch.copy(subtitleGestures=!it.touch.subtitleGestures))}}
            Text(uiResources.getString(R.string.ui_with_subtitles_selected_and_controls_hidden_start_in_the),color=Mute,style=androidx.tv.material3.MaterialTheme.typography.bodySmall)
            PlayerChoice(uiResources.getString(R.string.ui_orientation),listOf("auto" to uiResources.getString(R.string.ui_follow_device_setting),"sensor" to uiResources.getString(R.string.ui_automatic_rotation),"landscape" to uiResources.getString(R.string.ui_landscape),"portrait" to uiResources.getString(R.string.ui_portrait)),config.touch.orientation){v->update {it.copy(touch=it.touch.copy(orientation=v))}}
            Text(uiResources.getString(R.string.ui_tap_to_show_controls_double_tap_the_center_to),color=Mute,style=androidx.tv.material3.MaterialTheme.typography.bodySmall)
        }
        "audio"->PlayerSection(uiResources.getString(R.string.player_settings_listening_title)) {
            PlayerChoice(uiResources.getString(R.string.ui_night_listening),NightListening.choices,config.audioEffects.compression){v->update {it.copy(audioEffects=it.audioEffects.copy(compression=v))}}
            Text(uiResources.getString(R.string.ui_dynamic_compression_reduces_loud_effects_relative_to_dialogue_decoded),color=Mute,style=androidx.tv.material3.MaterialTheme.typography.bodySmall)
            val dialogueLevels = (0..AudioEffects.DIALOGUE_MAX_DB).map { level ->
                level.toString() to if (level == 0) uiResources.getString(R.string.ui_off) else "+$level dB"
            }
            PlayerChoice(uiResources.getString(R.string.ui_dialogue_boost), dialogueLevels, config.audioEffects.dialogueDb.toString()) { value ->
                update { it.copy(audioEffects = it.audioEffects.copy(dialogue = value.toInt())) }
            }
            Text(uiResources.getString(R.string.ui_dialogue_boost_help), color = Mute, style = androidx.tv.material3.MaterialTheme.typography.bodySmall)
        }
        "audio_output"->PlayerSection(uiResources.getString(R.string.player_settings_audio_output_title)) {
            SwitchChip(uiResources.getString(R.string.ui_hdmi_passthrough),config.passthrough){update {it.copy(passthrough=!it.passthrough)}}
            if (config.passthrough) {
                PlayerChoice(uiResources.getString(R.string.ui_passthrough_profile), listOf(
                    "auto" to uiResources.getString(R.string.ui_automatic),
                    "manual" to uiResources.getString(R.string.ui_selected_passthrough_formats),
                    "soundbar" to uiResources.getString(R.string.ui_arc_soundbar),
                ), config.passthroughMode) { value -> update { it.copy(passthroughMode = value) } }
                if (config.passthroughMode == "manual") {
                    val formats = listOf(
                        "ac3" to "Dolby Digital", "eac3" to "Dolby Digital Plus", "eac3joc" to "Dolby Digital Plus Atmos",
                        "dts" to "DTS", "dtshd" to "DTS-HD", "truehd" to "Dolby TrueHD",
                    )
                    formats.forEach { (id, label) ->
                        SwitchChip(label, id in config.formats) {
                            update { it.copy(formats = if (id in it.formats) it.formats - id else it.formats + id) }
                        }
                    }
                }
                var blocked by remember { mutableStateOf(PassthroughHealth.blocked(this@SettingsContent)) }
                if (blocked.isNotEmpty()) {
                    PlayerAction(uiResources.getString(R.string.ui_retry_blocked_passthrough)) {
                        PassthroughHealth.reset(this@SettingsContent)
                        blocked = emptySet()
                    }
                }
                SwitchChip(uiResources.getString(R.string.ui_iec_surround_experimental), config.surroundEngine) {
                    update { it.copy(surroundEngine = !it.surroundEngine) }
                }
            }
            SwitchChip(uiResources.getString(R.string.ui_preserve_decoded_surround), config.keepSurround) {
                update { it.copy(keepSurround = !it.keepSurround) }
            }
            PlayerChoice(uiResources.getString(R.string.ui_audio_track),listOf("quality" to uiResources.getString(R.string.ui_best_quality),"language" to uiResources.getString(R.string.ui_preferred_language),"default" to uiResources.getString(R.string.ui_file_default)),config.audioPick){v->update {it.copy(audioPick=v)}}
        }
        "audio_decoding"->PlayerSection(uiResources.getString(R.string.ui_audio_decoding)) {
            PlayerChoice(uiResources.getString(R.string.ui_audio_decoding),listOf("on" to uiResources.getString(R.string.ui_software_when_needed),"prefer" to uiResources.getString(R.string.ui_prefer_software),"off" to uiResources.getString(R.string.ui_device_decoders_only)),config.ffmpeg){v->update {it.copy(ffmpeg=v)}}
        }
        "audio_sync"->PlayerSection(uiResources.getString(R.string.player_settings_audio_sync_title)) {
            Text(uiResources.getString(R.string.ui_sound_delay_ms ,config.audioDelayMs.toString()),style=androidx.tv.material3.MaterialTheme.typography.bodyMedium)
            ButtonRow {PlayerAction(uiResources.getString(R.string.ui_25_ms)){update {it.copy(audioDelayMs=(it.audioDelayMs-25).coerceAtLeast(-2000))}};PlayerAction(uiResources.getString(R.string.ui_25_ms_ca896a)){update {it.copy(audioDelayMs=(it.audioDelayMs+25).coerceAtMost(2000))}}}
            Text(uiResources.getString(R.string.ui_bluetooth_delay ,config.bluetoothDelayMs?.let {uiResources.getString(R.string.ui_ms ,it.toString())} ?: uiResources.getString(R.string.ui_use_sound_delay)),style=androidx.tv.material3.MaterialTheme.typography.bodyMedium)
            ButtonRow {PlayerAction(uiResources.getString(R.string.ui_25_ms)){update {it.copy(bluetoothDelayMs=((it.bluetoothDelayMs ?: it.audioDelayMs)-25).coerceAtLeast(-2000))}};PlayerAction(uiResources.getString(R.string.ui_25_ms_ca896a)){update {it.copy(bluetoothDelayMs=((it.bluetoothDelayMs ?: it.audioDelayMs)+25).coerceAtMost(2000))}};PlayerAction(uiResources.getString(R.string.ui_use_sound_delay)){update {it.copy(bluetoothDelayMs=null)}}}
        }
        "audio_effects"->PlayerSection(uiResources.getString(R.string.player_settings_audio_effects_title)) {
            PlayerChoice(uiResources.getString(R.string.ui_audio_preset),AudioEffects.presets,config.audioEffects.preset){v->update {it.copy(audioEffects=it.audioEffects.copy(preset=v))}}
            EqualizerSettings(prefs,config.audioEffects){v->update {it.copy(audioEffects=v)}}
            PlayerChoice(uiResources.getString(R.string.ui_bass),(0..6).map {it.toString() to uiResources.getString(R.string.ui_db_024cae ,it.toString())},config.audioEffects.bass.toString()){v->update {it.copy(audioEffects=it.audioEffects.copy(bass=v.toInt()))}}
            PlayerChoice(uiResources.getString(R.string.ui_treble),(0..6).map {it.toString() to uiResources.getString(R.string.ui_db_024cae ,it.toString())},config.audioEffects.treble.toString()){v->update {it.copy(audioEffects=it.audioEffects.copy(treble=v.toInt()))}}
            PlayerChoice(uiResources.getString(R.string.ui_stereo_width),listOf(0,50,100,125,150,175,200).map {it.toString() to "$it%"},config.audioEffects.stereoWidth.toString()){v->update {it.copy(audioEffects=it.audioEffects.copy(stereoWidth=v.toInt()))}}
            PlayerChoice(uiResources.getString(R.string.ui_channels),AudioEffects.channelChoices,config.audioEffects.channels){v->update {it.copy(audioEffects=it.audioEffects.copy(channels=v))}}
            Text(uiResources.getString(R.string.ui_audio_effects_apply_to_decoded_sound_passthrough_stays_untouched),color=Mute,style=androidx.tv.material3.MaterialTheme.typography.bodySmall)
        }
        "subtitles"->PlayerSection(uiResources.getString(R.string.player_settings_subtitle_defaults_title)) {
            PlayerChoice(uiResources.getString(R.string.ui_at_start),listOf("foreign" to uiResources.getString(R.string.ui_for_foreign_audio),"always" to uiResources.getString(R.string.ui_always),"off" to uiResources.getString(R.string.ui_off)),subtitles.autoSelect){v->captions {it.copy(autoSelect=v)}}
            var languages by remember {mutableStateOf(subtitles.languages.joinToString(", "))}
            TvTextField(languages,{value->
                languages=value.take(120)
                SubtitleLanguages.parse(languages)?.let {codes->captions {it.copy(languages=codes)}}
            },Modifier.fillMaxWidth(),placeholder=uiResources.getString(R.string.ui_languages_en_fr_ja))
            if(SubtitleLanguages.parse(languages)==null)PlayerErrorText(uiResources.getString(R.string.ui_enter_up_to_8_language_codes_separated_by_commas))
            PlayerChoice(uiResources.getString(R.string.ui_text_size),listOf("small" to uiResources.getString(R.string.ui_small),"normal" to uiResources.getString(R.string.ui_normal),"large" to uiResources.getString(R.string.ui_large),"xlarge" to uiResources.getString(R.string.ui_extra_large)),subtitles.size){v->captions {it.copy(size=v)}}
            PlayerChoice(uiResources.getString(R.string.ui_text_background),listOf("outline" to uiResources.getString(R.string.ui_outline),"shadow" to uiResources.getString(R.string.ui_shadow),"box" to uiResources.getString(R.string.ui_box)),subtitles.background){v->captions {it.copy(background=v)}}
            SwitchChip(uiResources.getString(R.string.ui_preserve_authored_styling),subtitles.authoredStyles){captions {it.copy(authoredStyles=!it.authoredStyles)}}
            SwitchChip(uiResources.getString(R.string.ui_use_system_caption_style),subtitles.systemStyle){captions {it.copy(systemStyle=!it.systemStyle)}}
        }
        "subtitle_assistance"->PlayerSection(uiResources.getString(R.string.player_settings_subtitle_assistance_title)) {
            SubtitleAssistanceSettings(subtitles.assistance){value->captions {it.copy(assistance=value)}}
            SwitchChip(uiResources.getString(R.string.ui_community_subtitle_search),subtitles.stremioOpenSubs){captions {it.copy(stremioOpenSubs=!it.stremioOpenSubs)}}
        }
        "subtitle_style"->PlayerSection(uiResources.getString(R.string.player_settings_subtitle_style_title)) {
            SubtitlePresetSettings(prefs,subtitles){value->captions {value}}
            AdvancedSubtitleSettings(subtitles){value->captions {value}}
        }
        "appearance"->PlayerSection(uiResources.getString(R.string.player_settings_theme_title)) {
            val theme = if (prefs.theme == "night" && prefs.oled) "oled" else prefs.theme
            PlayerChoice(uiResources.getString(R.string.ui_theme), listOf(
                "system" to uiResources.getString(R.string.ui_follow_system),
                "day" to uiResources.getString(R.string.ui_light),
                "night" to uiResources.getString(R.string.ui_dark),
                "oled" to uiResources.getString(R.string.player_settings_oled),
            ), theme) { value ->
                prefs.theme = if (value == "oled") "night" else value
                prefs.oled = value == "oled"
                refresh()
            }
            PlayerPalettePicker(prefs.accent){value->prefs.accent=value;refresh()}
            SwitchChip(uiResources.getString(R.string.ui_glass_surfaces),prefs.navigationGlass){prefs.navigationGlass=!prefs.navigationGlass;refresh()}
        }
        "performance"->PlayerSection(uiResources.getString(R.string.ui_performance)) {
            PlayerChoice(uiResources.getString(R.string.ui_performance),listOf("auto" to uiResources.getString(R.string.ui_automatic),"low" to uiResources.getString(R.string.ui_low),"balanced" to uiResources.getString(R.string.ui_balanced),"high" to uiResources.getString(R.string.ui_high)),prefs.devicePerformance){v->prefs.devicePerformance=v;refresh()}
        }
        "privacy"->PlayerSection(uiResources.getString(PlayerUiLabels.PRIVATE_MEDIA)) {
            PrivacySettings()
        }
        "backups"->PlayerSection(uiResources.getString(R.string.ui_backups)) {
            PlayerBackupSettings {refresh()}
        }
        "updates" -> PlayerUpdatesSettings(updates)
        "about"->PlayerSection(uiResources.getString(R.string.ui_about)) {
            PlayerBrandLockup()
            Text(uiResources.getString(R.string.ui_an_independent_player_for_android_and_android_tv_no),color=Mute,style=androidx.tv.material3.MaterialTheme.typography.bodySmall)
        }
        "legal"->PlayerSection(uiResources.getString(R.string.player_settings_legal_title)) {
            PlayerAction(uiResources.getString(R.string.ui_privacy_policy)) {
                runCatching {startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW,
                    android.net.Uri.parse("https://github.com/PrimeN/Ember-Player/blob/main/docs/privacy.md")))}
            }
            PlayerLegal()
        }
        "cache"->PlayerSection(uiResources.getString(R.string.ui_cache)) {
            Text(uiResources.getString(R.string.ui_disposable_artwork_thumbnails_and_temporary_data_can_be_recreated),color=Mute,style=androidx.tv.material3.MaterialTheme.typography.bodySmall)
            PlayerAction(uiResources.getString(R.string.ui_clear_disposable_caches)){scope.launch {val result=withContext(Dispatchers.IO){runCatching {CacheManagement.clear()}};android.widget.Toast.makeText(this@SettingsContent,if(result.isSuccess)uiResources.getString(R.string.ui_cache_cleared) else uiResources.getString(R.string.ui_some_cached_data_could_not_be_cleared),android.widget.Toast.LENGTH_LONG).show()}}
        }
    }
}
@Composable
internal fun PlayerChoice(label:String,options:List<Pair<String,String>>,value:String,pick:(String)->Unit) {
    val uiResources=androidx.compose.ui.platform.LocalResources.current
    var open by remember {mutableStateOf(false)}
    val selected = options.firstOrNull { it.first == value }?.second ?: value
    if (LocalTvSettingsTitle.current != null) {
        Focusable({ open = true }, Modifier.fillMaxWidth().semantics { stateDescription = selected }, radius = TvTokens.Shape.Control,
            container = Wash, focusedContainer = PillColor, focusedContent = OnPillColor,
            outline = false, focusedScale = TvTokens.Focus.None) {
            Row(Modifier.fillMaxWidth().heightIn(min = 42.dp).padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(label, Modifier.weight(1f), fontSize = TvTokens.Type.Label.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(selected, Modifier.widthIn(max = 240.dp), fontSize = TvTokens.Type.Compact.sp, textAlign = TextAlign.End,
                    color = LocalContentColor.current.copy(alpha = .8f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, Modifier.size(20.dp))
            }
        }
    } else {
        Chip(uiResources.getString(R.string.ui_label_value, label, selected), maxLines = 1, dropdown = true) { open = true }
    }
    if(open)OptionMenu(label,options.map {(id,name)->MenuOption(name,id==value){pick(id)}},{open=false})
}
@Composable
private fun PlayerLegal() {
    val uiResources=androidx.compose.ui.platform.LocalResources.current

    var chosen by remember {mutableStateOf<Pair<String,String>?>(null)}
    var pickingLicense by remember { mutableStateOf(false) }
    val context=androidx.compose.ui.platform.LocalContext.current
    val licenses=listOf(uiResources.getString(R.string.ui_gpl_v3_playback_engines) to "player-GPL-3.0.txt",uiResources.getString(R.string.ui_apache_2_0_androidx_media3_and_libraries) to "Apache-2.0.txt",
        uiResources.getString(R.string.ui_fraunhofer_mpeg_h) to "Fraunhofer-FDK-MPEG-H.txt",uiResources.getString(R.string.ui_libmpv_android_wrapper) to "libmpv-wrapper-MIT.txt",
        uiResources.getString(R.string.ui_iamf_decoder_notices) to "IAMF-NOTICES.txt",
        uiResources.getString(R.string.ui_libaums_usb_notices) to "libaums-NOTICE.txt","SQLCipher" to "SQLCipher-LICENSE.txt","SMBJ-RPC" to "SMBJ-RPC-BSD.txt","JSch" to "JSch-BSD.txt",uiResources.getString(R.string.ui_apache_commons_notices) to "Commons-IO-Lang-NOTICE.txt",uiResources.getString(R.string.ui_apache_commons_net_notices) to "Commons-Net-NOTICE.txt",
        uiResources.getString(R.string.ui_fast_upscaling_shader_mit) to "Anime4K-MIT.txt",uiResources.getString(R.string.ui_jsch_compression_notices) to "JSch-JZlib-BSD.txt",uiResources.getString(R.string.ui_jsch_password_hashing_notices) to "JSch-jBCrypt-ISC.txt",uiResources.getString(R.string.ui_android_ndk_notices) to "Android-NDK-29-LLVM-NOTICE.txt")
    val licenseLabel = uiResources.getString(R.string.player_settings_licenses)
    PlayerAction(licenseLabel) { pickingLicense = true }
    if (pickingLicense) {
        val notices = uiResources.getString(R.string.ui_native_playback_notices) to "Launcher-Playback-NOTICE.txt"
        OptionMenu(licenseLabel, (licenses + notices).map { entry ->
            MenuOption(entry.first) { chosen = entry }
        }, { pickingLicense = false })
    }
    PlayerAction(uiResources.getString(R.string.ui_google_cast_sdk_terms)) {runCatching {context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW,android.net.Uri.parse("https://developers.google.com/cast/docs/terms")))}}
    PlayerAction(uiResources.getString(R.string.ui_android_sdk_terms)) {runCatching {context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW,android.net.Uri.parse("https://developer.android.com/studio/terms.html")))}}
    chosen?.let {(title,file)->
        var text by remember(file){mutableStateOf(uiResources.getString(R.string.ui_loading_license))}
        LaunchedEffect(file) {
            text = withContext(Dispatchers.IO) {
                runCatching {
                    context.assets.open("licenses/$file").bufferedReader().use { it.readText() }
                }.getOrDefault(uiResources.getString(R.string.ui_license_unavailable_see_the_source_repository))
            }
        }
        PlayerLicenseDialog(title,text){chosen=null}
    }
}

@JvmName("PlayerChoiceResourceOptions")
@Composable
internal fun PlayerChoice(label:String,options:List<Pair<String,Int>>,value:String,pick:(String)->Unit) {
    val resources=androidx.compose.ui.platform.LocalResources.current
    PlayerChoice(label,options.map {it.first to resources.getString(it.second)},value,pick)
}
