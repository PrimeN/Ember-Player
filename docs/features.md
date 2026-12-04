# Features

Ember Player runs on Android phones, tablets and TVs. See the [library and settings guide](settings.md) for navigation, filters and saved browsing choices.

## Playback

- **Two playback cores:** Launcher’s Media3 fork and mpv, each available as a manually selected playback core, with automatic recovery where available. The player explains automatic core choices and renderer recovery. mpv exposes source-provided programs, HLS quality variants and editions; seekable video keeps its position when switching. The selected program follows background audio handoff and return to the player.
- **Software audio:** AC-3, E-AC-3, DTS, TrueHD and other common formats are bundled. Media3 can decode supported MPEG-H streams to stereo PCM and play unencrypted IAMF in MP4 with Opus, FLAC or PCM. For supported tracks in seekable local MP4-family files, mpv can use the bundled decoders to prepare a temporary PCM track. With a known duration and a working Android proxy descriptor, playback can start while decoding continues. AAC-based IAMF, encrypted tracks and private media are outside that mpv conversion path. Decoder and audio-output details appear in playback diagnostics.
- **Automatic core choices:** known filenames guide opaque file URLs, and successful playback choices are remembered privately for seven days. Reset them in Settings with Reset decoder memory. Explicit core selections take priority. Supported RTMPS and SRTP streams open directly in mpv.
- **Player interfaces:** Glass, Ember, Basic and Streaming controls.
- **Files and USB:** select media through Android's document picker, including multiple files for a playback queue.
- **Device folders:** remember chosen folders, browse video/audio files, search and sort, select multiple files, share, rename, move or delete where the storage provider permits it. Each folder remembers its last-played file; rename/move preserves playback positions, track choices and scene bookmarks.
- **Network folders:** SMB, SFTP, WebDAV, FTP and FTPS, with on-demand SMB discovery and authenticated share browsing.
- **Stream URLs and Open with:** play supported network URLs or open media supplied by another application.
- **Resume and bookmarks:** saved positions, named scene bookmarks with a per-video limit and confirmed profile-scoped cleanup, queue ordering, repeat modes and chapter navigation, including Matroska and MP4 chapter metadata.
- **Saved playlists:** keep reusable file, stream and network-folder queues, with shuffle and repeat. Saved network items reconnect through their account and file references when reopened.
- **Encrypted backups:** export and restore player settings, positions, bookmarks, playlists and connection details using a password. Backups include no video files; Android storage permissions may need to be renewed on another device.
- **Subtitles:** embedded tracks and manual text/bitmap subtitles, including SRT, VTT, ASS/SSA, TTML, SAMI and paired VobSub files. Timing, speed, custom fonts, colours, outlines, spacing and encoding controls are available. libass renders authored styling for eligible ASS subtitles in Media3 playback. Dual subtitles use mpv. Find matching subtitle files beside a video or in a chosen folder. Manual file choices are remembered privately for each video. Imported font files need to be installed again after restoring a backup on another device.
- **Online subtitles:** enable OpenSubtitles.com and add an API key in Subtitle settings to search videos from the library, USB, or network shares. Ember Player can match a seekable file using its first and last 64 KB, then search by filename when an exact match is unavailable. Optional account sign-in renews when the provider expires the session.
- **Offline subtitle assistance:** optional translation through Android’s installed on-device language models (Android 12+) and read-aloud through installed offline speech voices. No cloud translation, API keys or automatic model downloads. Availability depends on the device; original subtitles remain available.
- **Private media:** hide selected files and folders behind a PIN, lock the private area, and disable playback history or clear saved activity, including bookmarks and remembered track selections, across profiles. Private playback stays out of background audio, picture-in-picture and system media controls. This protects access inside the app; original files are not encrypted or hidden from other apps. Encrypted backups include privacy settings.
- **USB browsing:** browse permitted audio and video on removable drives Android has mounted and indexed, even without a document picker. Media access is requested when you open a drive; supported filesystems and indexing depend on Android. Drive removal stops playback and releases its file handles. The system picker remains available for other files.

- **Sound and picture:** track selection, HDMI passthrough, lip sync, separate Bluetooth delay, ten-band equalizer with saved presets, bass/treble, stereo width, picture fit, frame-rate matching and optional deinterlacing. Sound effects apply to decoded audio; passthrough keeps the original audio.
- **Device-aware performance:** automatic, low, balanced and high settings; optional glass surfaces and remembered working video decoders.
- **Seek thumbnails:** local previews and background thumbnails for eligible seekable HTTP(S) files in Media3 playback. Stream previews use the playback buffer to pace extraction. Enable 4K and HDR previews separately in Player settings. Private media is excluded from preview generation.
- **Dialogue boost:** raise the centre channel in decoded 5.1 or 7.1, including supported Compatibility playback that mixes surround to stereo.
- **Precise playback controls:** enter an exact position in seconds, MM:SS or HH:MM:SS, including milliseconds. Choose a custom speed from 0.25× to 4× alongside the presets. Entered timestamps use precise seeking and preserve pause state.
- **Touch controls:** choose independent left, centre and right double-tap actions and edge widths; swap brightness/volume sides or turn horizontal seeking off. By default, double-tap to seek or pause, swipe to seek or change volume/brightness, pinch to zoom, and hold for a configurable temporary playback speed. Gestures and rotation are configurable; playback lock has an explicit unlock button and Back-key escape.
- **Picture enhancement:** GPU upscaling is on by default, with a master off switch and individual controls in Settings → Picture & HDR → Picture enhancement and Player options > Video. Media3 uses Lanczos; mpv also offers a bundled fast enlargement shader. Brightness, contrast, saturation, gamma, hue and sharpness start neutral, with optional presets. HDR and protected playback keep their supported output path.
- **Saved picture/shader profiles:** name and reuse up to 16 combinations of picture adjustments, upscaling/shader switches, debanding, frame smoothing and HDR output. Apply a default or remember a profile for a media item. Assignments use private hashed identities and are bounded to the most recent 256; deleting a profile clears its assignments. Profiles are included in encrypted backups. Edits while a media profile is active update that named profile.
- **Advanced mpv decoding:** choose Automatic, direct hardware, copied hardware frames, full-quality software or lighter software decoding. Lighter decoding skips some deblocking to lower CPU work. Automatic can recognize 10-bit H.264 on NVIDIA Shield and use full-quality software; explicit manual and source rules retain priority.
- **Optional HDR-to-SDR output:** mpv provides BT.2390, Reinhard, Hable, Mobius, Gamma and highlight-clipping tone curves, hue-preserving desaturation or hard gamut clipping, and a configurable SDR peak. Scene-peak analysis is optional and off by default to reduce GPU work. Automatic routing keeps protected and device-specific audio paths supported; explicit Media3 stays selected. Normal HDR output remains the default.
- **Network and buffering:** adjust connection/read timeouts for both cores and choose a buffer preset or custom forward/rewind memory, read-ahead and refill limits. A device memory cap protects constrained devices; byte-limited rewind is mpv-only. HTTP timeout changes take effect when reopening the stream.
- **Renderer and output controls:** mpv playback offers Automatic, Stable GPU and Advanced GPU. Automatic starts with gpu-next and can recover once to Stable GPU if renderer initialization or playback fails. Stable GPU remains a manual choice. Experimental SDR-to-HDR expansion is off by default and needs the advanced renderer, a reported HDR10 display and confirmed Android BT.2020/PQ surface metadata. Unsupported paths retain normal output. This is local inverse tone mapping, not AI or recovery of missing HDR detail; confirmed metadata does not prove the television's active HDR mode.
- **Compare picture processing:** switch temporarily between original output and saved processing without changing framing or playback position. Closing the comparison restores saved processing. Playback diagnostics distinguish source HDR/profile data, requested conversion, renderer and surface metadata; unverified Dolby Vision RPU/FEL processing remains labeled as such.
- **Saved styles and framing:** save up to 12 subtitle appearance presets without changing languages or providers, and optionally remember zoom, aspect ratio and magnification per video. These preferences are included in encrypted backups; custom font files may need to be imported again.
- **Night listening:** optional Gentle and Night compression reduce the gap between quiet dialogue and loud effects. The cores process decoded PCM; encoded surround passthrough stays unchanged.
- **Subtitle style preview:** see the selected font, outline/shadow, colours, background, alignment, spacing, size and position in a compact video-shaped sample. System captions retain priority; authored styles may override the displayed defaults during playback.
- **Frame inspection:** move forward or backward through individual frames while paused in mpv playback. The player reports the resulting timestamp rather than estimating a frame count. Switching preserves working audio; unsupported tracks keep their current core.
- **Responsive seeking:** repeated seek inputs combine over a short fixed window to reduce decoder work. The displayed target updates immediately; entered times, resume positions and chapter jumps remain precise.
- **Optional subtitle gestures:** with controls hidden and subtitles selected, start in the lower third to adjust timing horizontally, position vertically or text size with a pinch. Changes apply when released, with size and position remembered; cancellation restores the preview. System caption styling keeps priority. Remote users retain the subtitle menu controls.
- **Optional background audio:** keep sound playing with the screen off or while using another app, with notification, lock-screen, headset and Bluetooth controls. Return through the notification or the Playing entry on the media browser. Playback hands ownership to a foreground media service; returning to video reopens it at the current position. Picture in picture takes priority when enabled.

Format support depends on the core, device decoders, audio output and display. HDR10+, Dolby Vision and encoded surround output require compatible hardware. There is no promise that every format or profile works on every device.

### Receivers and USB drives

- Send the selected media to a Google Cast or DLNA receiver on the same IPv4 local network. Open Playback options → Cast to a receiver. Google Cast setup starts only when enabled on that screen and requires compatible Google Play services; DLNA discovery works independently.
- Remote controls include play/pause, seeking, volume and disconnect, with background playback controls in the media notification. The app relays media through temporary URLs restricted to the chosen receiver. Saved server headers and upstream URLs stay on the device. Private playback, DRM and separately linked audio/video sources cannot be sent.
- The receiver must support the media format. Casting does not provide video transcoding; HDR, audio formats and adaptive-stream support depend on the receiver.
- Browse supported FAT32 USB mass-storage drives directly, including files missing from Android’s index. Access is read-only and requested explicitly. Other filesystems continue to use Android’s mounted-drive or document-provider access.
- Direct USB playback keeps its drive connection until playback ends. Its temporary queues are not saved as playlists. When private media is enabled, use Android’s USB/document browser to preserve protected document identities.

### Library and media tools

- Search across saved media folders using an encrypted local index. Newly added folders are scanned automatically in a background job. Startup refreshes a stale index; a manual refresh remains available. Private files and forgotten roots are excluded from results. The saved-folder browser also searches and naturally sorts all entries in the current folder before paging, without recursively searching its children. Local card previews share their duration metadata so unplayed videos can show a running time.
- Set a sleep timer for a preset or custom duration, or stop at the end of the current item. It applies to video and background audio, with a fade during the final minute of a timed countdown. Google Cast uses stream volume for fading; DLNA receivers stop at the deadline without changing their device-wide volume.
- Save a screenshot to a destination you choose. Captures include captions in both cores, up to 4K without upscaling. They are unavailable for private playback and protected video surfaces. HDR captures remain available with a warning that colours may differ from playback.
- Mark a clip start and end from Playback options, then export an MP4 without changing the source. Export copies encoded samples directly to a seekable destination, retaining the source codec and selected audio track. Boundaries expand to video keyframes. When the selected audio cannot be copied to MP4 or is external, an explicit video-only export is offered. Unsupported video formats are reported rather than re-encoded. Keep playback open during export; progress and cancellation are available in Playback options.
- Download direct HTTP/HTTPS media files for offline use. Downloads are explicitly started, run with a foreground notification, and can be paused or resumed when the server supports byte ranges and validators. Saved URLs and download metadata are encrypted. Adaptive playlists and DRM streams are excluded; downloads interrupted by Android can be resumed manually.


[Build from source](building.md) · [Privacy](privacy.md) · [Back to Ember Player](../README.md)


## Library views

Open **View and sort** from the library toolbar. Choose **Home** for the media
shelves, **All files** to browse the full catalog, or **Folders** for saved
device folders. Media and folder layouts are saved separately. The media
catalog can sort by name, date modified, last played, watch status, or saved
duration. Folder browsing supports name, date modified, and size.

On first launch, Ember Player can ask for Android media permission. You can
defer the request and keep using individually selected files and folders. In
**Network**, use **Add server** to save a connection.

## App updates

In GitHub builds, go to **Settings → About → Updates** to check for a newer
stable release, read its release notes, and start the download. Android asks
before installing the verified update. The Updates page shows installation
progress and results. Cached downloads are removed when the new version starts. You can turn off the daily automatic
check on the same screen. Google Play builds update through Play.

GitHub builds also offer **Beta / test builds** under **Settings → About →
Updates**. It checks successful signed Actions builds from the beta branch.
The app verifies the archive checksum and the APK’s signing certificate before
opening Android’s installer. Test artifacts expire after seven days and are
downloaded through nightly.link, a third-party service. Beta downloads can fail
if that service is unavailable. Turning the option off checks for the next
installable stable release.
