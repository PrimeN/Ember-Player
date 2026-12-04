# Changelog

## [Unreleased]

- Send playback identity headers to secondary CDN and audio origins while limiting credentials to the main stream origin.
- Renew expired OpenSubtitles.com sessions and search local and shared videos by file fingerprint or cleaned filename.
- Size native playback buffers from device RAM and let a new mpv seek interrupt a pending PCM read.
- Use the Ember notification icon for update confirmations and explain when reminders are disabled.

- Keep resume history when removable media is unavailable. Offer to select more videos or grant full access after Android grants selected-video access.
- Scope custom stream headers to the stream origin and block HTTPS-to-HTTP redirects when custom headers are configured.
- Report buffering while mpv waits for decoded MPEG-H or IAMF audio. Use native Media3 buffer allocations and base session limits on the device memory class.
- Reuse recent library availability checks and cache new thumbnails using lossy WebP or JPEG.
- Show an installation confirmation notification for updates when notifications are allowed.

- Move the TV library toolbar inward so Home controls stay clear of screen edges.

- Refresh saved media folders when Ember Player opens. Remove deleted files from the library and playback history, and check local files before opening playback.
- Keep local thumbnails in a disk cache for faster browsing. Remove previews for deleted media and expire old thumbnails using the image-cache setting.

- Show settings directly in their categories with icon-labeled groups and an Advanced settings switch. Preview each playback layout before choosing it. Split About into About, Legal and Updates pages.
- Make the shader profile editor more compact, add an OLED true-black theme and center the library shortcuts on TV.
- Retry a reclaimed hardware codec on the same playback route and keep decoder memory through recovery. Reuse ASS overlay bitmaps during animations.
- Start supported local IAMF and MPEG-H tracks in mpv while decoding continues on devices that support seekable proxy descriptors.
- Install verified updates through Android’s package sessions, report progress and results, and remove previous versions’ cached update files at startup.
- Use theme colors for TV shortcuts and show advanced settings in search when Advanced settings is enabled.
- Explain optional device media access on the first launch. Redesign Network and Folders with compact server and folder rows, an Add server action, and smaller connection dialogs.
- Open View and sort from the library toolbar to choose Home, All files, or Folders, set list or grid layout, and change sorting and media filters.

## [1.0.2]

- Add **Beta / test builds** under **Settings → About → Updates** in GitHub APKs. Enable it to check for signed beta builds from GitHub Actions. Stable updates are selected by default.
- Verify the test archive checksum and the APK’s version and signing certificate before installation. Turning the toggle off checks for the next installable stable release.
- Give beta builds increasing Android version codes so they can update in place. Ember Player 1.0.2 can also upgrade the 1.0.2 test builds.

[Update guide](docs/features.md#app-updates)

## [1.0.1]

### Library and updates

- Build signed APK artifacts in Actions on main, beta and alpha. Publishing a release remains a separate step.
- Browse internal storage and mounted drives with Ember Player’s folder picker. Use it for library folders, private media and nearby subtitles.
- Fit at least six and a quarter posters per row on TV. Reduce spacing in TV settings and share Launcher’s colour options.
- Generate thumbnails for supported library media and show watched, playlist and resume indicators on poster cards.
- Add daily and manual update checks, release notes and verified installations from Settings → About → Updates in GitHub builds. Google Play builds use Play updates.
- Streamline playback settings and open audio and subtitle pickers in the bottom corner. Restore remote focus to the control that opened a picker.
- Fix private-media PIN setup when local encrypted storage takes time to initialize.

### Playback

- Keep HDR, Dolby Vision and protected video on Media3’s direct rendering path. Rebuild playback at the current position when disabling an active effects pipeline.
- Keep mpv’s HDR peak analysis off until it is enabled in picture settings.
- Adopt Ember Launcher 1.5.0’s Media3 fork and per-instance mpv engine for standard and compatibility playback. Use Launcher’s native ASS rendering, AVI timing corrections, Dolby Vision conversion and startup recovery.
- Add automatic, manual and ARC soundbar passthrough profiles, plus opt-in IEC surround output. Retain the existing page-aligned IAMF decoder and local PCM fallback for supported IAMF and MPEG-H tracks.
- Generate seek thumbnails in the background for eligible streamed files, with separate 4K/HDR opt-in. Add centre-channel dialogue boost for decoded surround.
- Preserve request headers and stream types from external players. Route opaque HLS and DASH links from the server response and keep progressive streams on the file path.
- Recover from Compatibility startup failures in Automatic mode and retain the declared manifest type through core switches and background playback.
- Fix Media3 startup error 1004 when the audio pipeline requests output before supplying its first PCM buffer.
- Use Launcher’s bitrate-aware load controller for startup, refill and the five-second seek-back buffer. Keep reloading Player’s stream settings on prepare.
- Use Launcher’s cinema refresh-rate matching and wait for HDMI to settle after switching modes. Estimate cadence from video timestamps when file metadata omits it, and retry with PCM if HDMI passthrough repeatedly underruns.
- Default to the Ember playback controls and group the diagnostics HUD for TV and narrow screens. Show frame cadence, decoder drops, and buffering alongside the source and decoded HDR formats.
- Prefer display modes with even frame repeats over 2:3 pulldown when automatic frame-rate matching is enabled.

## [1.0.0]

Ember Player 1.0.0 brings the Ember Launcher palette and a simpler library to
Android phones, tablets and TVs, along with updates to both playback cores.

### Library and controls

- Browse Continue watching, library shortcuts and video shelves with a consistent layout across phone, tablet and TV. Phones and tablets use a floating Home, Files, Settings and Search dock. TV has visible D-pad focus and direct access to Browse and Search.
- Find media filters, sort order, grid or list view and catalog refresh under More options. The menu shows the saved filter and sort order. The Glass and Ember playback overlays keep Back above the video and stack the bottom controls in narrower windows.
- Search and naturally sort complete saved folders, see durations before playing files, and reuse listings for paging, search and sort during the same visit. Ship startup profiles for phone and TV library navigation.

### Playback, audio and subtitles

- Select Automatic, Media3 or mpv from Settings or during playback. The player explains core and renderer choices. mpv exposes programs, live quality variants and editions. Automatic rendering starts with gpu-next and can recover to Stable GPU.
- Add decoded PCM for supported IAMF and MPEG-H tracks in seekable local MP4-family files during mpv playback. The path has format and storage requirements, and immersive passthrough depends on the device and selected core. [Format details](docs/features.md)
- Honor PCM and manual passthrough settings in Media3. See the active audio decoder and negotiated output in playback diagnostics. Automatic routing takes explicit decoder and tunneling choices into account.
- Render eligible authored ASS subtitles with libass over Media3. Improve subtitle timing and ownership during core changes, and preserve subtitle-off selections across program changes.
- Improve recovery for audio decoder errors, background playback and HTTP failures. Preserve playback state during core switches and report HDR surface and decoder diagnostics more clearly.
- Update mpv to 0.42.0, the Android wrapper to 1.1.0 and the FFmpeg filters to 9.0.2. Fix background artwork, unknown-length WebDAV playback, unreadable folder-history writes, subtitle ZIP handling and remote Menu presses during playback startup.

### Downloads and requirements

- Install the universal APK or choose a smaller ARM64 or ARM32 APK. The Android App Bundle is available for store distribution. Android 10 or newer is required. Release downloads include SHA-256 checksums.
- Find the privacy policy and bundled dependency notices under Settings → About. Updated guides cover the library, settings, build process and translation contributions. [Screenshot gallery](docs/screenshots/README.md) · [Build and signing](docs/building.md)

## [0.8.5]

A broad update to playback, the media library and the phone and TV interfaces.

- **Library and playlists:** automatic background folder scans that resume after interruptions, natural sorting, better recent and Continue watching shelves, improved search including partial Chinese and Japanese titles, and playlist imports from the queue with entry reordering.
- **Phone and TV controls:** clearer navigation, consistent buttons and settings, stable artwork and card layouts, readable warnings, better accessibility, remote-scrollable licenses and seek buttons that follow your chosen interval.
- **Background playback and PiP:** Media3 system media controls, Android Auto support, PiP playback buttons and sizing, smoother transitions and improved screen-off handoff.
- **Playback and subtitles:** local and authenticated-stream chapters, MP4 chapter support, chapter-based intro and credits skipping, improved Compatibility audio timing and captions, Traditional Chinese decoding and better imported-font names.
- **Cast and network files:** saved receiver progress, restored volume after sleep-timer fading, more reliable TV discovery, SFTP fingerprint confirmation and key sign-in, and separate SMB options for guest and older servers.
- **Clips and screenshots:** lossless, keyframe-aligned MP4 clips using the selected audio track, an explicit video-only fallback, broader document-provider support, and screenshots with subtitles up to 4K with an HDR colour warning.
- **Privacy and saved data:** stronger PIN and backup protection, current-PIN checks for protection changes, safeguards and recovery for unreadable lists, safer backup restores, and activity clearing that includes bookmarks and remembered tracks. Saved bookmarks no longer share a title limit across profiles.
- **Maintenance:** Android 16 compatibility, refreshed dependencies, a verified Gradle wrapper, isolated release signing and removal of unused integrations.

## [0.7.5]

The first public Ember Player release for Android phones, tablets and TVs.

### Playback

- Standard playback through AndroidX Media3/Nextlib and a Compatibility engine
  using libmpv, with automatic recovery and remembered working decoder choices.
- Local files, streams, saved folders and playlists; SMB, SFTP, WebDAV, FTP and
  FTPS connections, mounted storage and supported read-only FAT32 USB access.
- Resume, watched-state tracking, chapters, scene bookmarks, queues, shuffle,
  repeat, A–B repeat, exact seeking, custom playback speeds and frame inspection
  in Compatibility playback.
- Touch gestures and remote controls, sleep timers, picture-in-picture and
  optional background audio with system media controls.

### Sound, picture and subtitles

- Bundled software audio decoding for formats including AC-3, E-AC-3, DTS and
  TrueHD, plus supported MPEG-H and IAMF playback paths.
- Track selection, supported audio passthrough, timing and Bluetooth lip-sync
  controls, equalizer presets and optional night listening.
- Picture profiles, GPU upscaling, framing, deinterlacing and configurable
  HDR-to-SDR tone mapping; experimental SDR-to-HDR expansion is optional.
- Embedded and external subtitles, timing and appearance controls, custom fonts,
  style previews, saved presets and dual subtitles in Compatibility playback.
- Optional subtitle translation and read-aloud using installed on-device
  services and language resources; availability depends on the device.

### Library, devices and privacy

- Adaptive phone, tablet and TV layouts with Ember branding, media shelves,
  Continue watching, searchable settings and four playback-control layouts.
- Encrypted local media indexing, playlists, saved connections and
  password-encrypted settings backups.
- PIN-protected private media, configurable history and resume preferences.
- Optional Google Cast and DLNA, direct-file downloads, screenshots and MP4 clip
  export, with limitations documented in the feature guide.

### Requirements and downloads

- Android 10 or newer, with ARM64 or ARMv7 processors.
- Install `ember-player-0.7.5.apk`; `SHA256SUMS.txt` provides its checksum.
- Local playback needs no account or API key. Network services and receiver
  integrations remain optional.
- Codec profiles, HDR/Dolby Vision output, surround passthrough and receiver
  playback depend on the engine, device and connected equipment. Software AC-4,
  encrypted/AAC-based IAMF and universal Dolby Vision FEL support are not included.

[Feature details](docs/features.md) · [Privacy](docs/privacy.md) · [Build and signing](docs/building.md)
