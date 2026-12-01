# Playback dependencies and source

## Direct dependencies

All versions are pinned in `app/build.gradle.kts`.
Gradle compiles the Dolby Vision JNI bridge with Android NDK 29.0.14206865
and CMake 3.22.1. Playback requires no API key or account.

| Dependency | Version | Purpose |
|---|---|---|
| AndroidX Media3 RTSP | 1.8.0 | RTSP source handling |
| AndroidX Media3 SmoothStreaming | 1.8.0 | SmoothStreaming manifests/segments |
| `io.github.abdallahmehiz:mpv-android-lib` | 0.2.2 | Manually selectable mpv core and native libass captions |
| `com.hierynomus:smbj` | 0.15.0 | Encrypted/signed SMB3 file access |
| `com.rapid7.client:dcerpc` | 0.12.13 | Authenticated SMB share enumeration |
| `commons-io:commons-io` / `org.apache.commons:commons-lang3` | 2.22.0 / 3.22.0 | RPC I/O and value helpers |
| `com.github.mwiede:jsch` | 2.28.8 | SFTP with a pinned host key |
| `commons-net:commons-net` | 3.13.0 | FTP and certificate-verified FTPS |

Player uses Ember Launcher's Media3 1.8.0 fork for the core, HLS, extraction and
data sources. Launcher incorporates the Nuvio playback engine with FFmpeg audio,
libgav1 video, libass subtitles and libdovi conversion. Stock modules such as
Media3 Session and Transformer target the same 1.8.0 ABI.

SMBJ's runtime dependencies resolve to SLF4J API 2.0.18, Bouncy Castle 1.85.2, mbassador
1.3.0 and asn-one 0.6.0. Commons IO is pinned to 2.22.0. SMBJ-RPC uses the existing SMBJ 0.15.0 transport; its older transitive dependencies are not imported. Gradle resolves these;
no logging backend that records private requests was added.

### Android SMB RPC adaptation and rebuild

`PrepareSmbRpc` in `app/build.gradle.kts` downloads the unmodified Maven Central
`com.rapid7.client:dcerpc:0.12.13` JAR, verifies SHA256
`ea3f970d4b6f5bedbca843551b9c4fe250de34942aa02e02a7f957a402f5cbb8`,
then rewrites constant-pool references from desktop-only
`java.rmi.UnmarshalException` and `java.rmi.MarshalException` to Ember's
`RpcParseException` (`IOException`).
Both constructor signatures, protocol instructions and upstream resource files
remain intact. This is an Ember modification, not an upstream Android release.
It does not suppress missing-class warnings or bundle a desktop RMI runtime.
The source for the exact dependency is available from
[SMBJ-RPC tag dcerpc-0.12.13](https://github.com/rapid7/smbj-rpc/tree/dcerpc-0.12.13)
and the matching Maven `-sources.jar`; its complete license is bundled in
`app/src/main/assets/licenses/SMBJ-RPC-BSD.txt` and shown in Legal.

An ordinary `gradle :app:assembleRelease` rebuilds the adapted JAR automatically
under `app/build/android-smb-rpc/`. No generated JAR is committed. Removing that
directory and rebuilding reproduces it from the pinned artifact. A unit test
exercises a malformed RPC response through the adapted exception path.

## Playback behaviour from Launcher beta

Player follows the engine changes through [Launcher beta 4112e4b](https://github.com/PrimeN/Ember-launcher-beta/commit/4112e4b8f0d39280368527c31699171492bc9037)
and keeps the later main-repository fix for unlabelled Dolby Vision profile 8 MKVs. The port uses
the same Media3 binaries and Dolby Vision extractors, uses the bitrate-aware loading policy with
Player’s per-source settings, and applies Launcher's display cadence selection and HDMI settling.
AVI and H.264 corrections, the late-frame and startup watchdogs, libass, the optional IEC surround
sink, dialogue boost and passthrough recovery also run in Player. Player retains its aligned IAMF
decoder and single-reader intake for external HTTP handoffs. The app that supplies an external URL
continues to own source selection and renewal.

## Native packaging and source

- Employed binaries and playback sources come from
  [Ember Launcher 1.5.0](https://github.com/PrimeN/Ember-Launcher/tree/303972aee7b74beb3889f47822d7abdd4b5ff825),
  including its [playback dependency inventory](https://github.com/PrimeN/Ember-Launcher/blob/303972aee7b74beb3889f47822d7abdd4b5ff825/player-dependencies.md).
  Gradle checks the forked AARs and libdovi headers and archives against
  `app/libs/checksums.sha256`.
- The background seek thumbnail engine and cache come from
  [Launcher’s seek-preview fix](https://github.com/PrimeN/Ember-Launcher/commit/474c6d36a685041435d4d8934a9303e2e2083c9a).
  Player scopes the worker to one playback visit and uses its existing HTTP relay.
- [NuvioTV](https://github.com/NuvioMedia/NuvioTV) supplies the Media3 fork and
  associated playback code. Media3 is Apache 2.0, including the relocated AVI
  and Matroska code. Nuvio's Media3 fork sources are in the
  [media repository](https://github.com/halibiram/media/tree/feature/nuvio-engine-config-api).
  The corresponding native code includes FFmpeg n7.0.2, libgav1, and
  nuvio-libass, which draws on libass, Plezy and libass-android.
- [mpv-android-lib 0.2.2](https://github.com/abdallahmehiz/mpv-android/tree/v0.2.2)
  supplies per-instance libmpv. The Android wrapper is MIT and its FFmpeg and
  mpv build configuration is GPLv3. Gradle checks the Maven AAR hash and
  redacts the verbose JNI log format before packaging. The mpv FFmpeg libraries
  are shared within mpv. Media3's `libffmpegJNI.so` links its own static FFmpeg.
- [dovi_tool and libdovi](https://github.com/quietvoid/dovi_tool) provide the RPU
  parser used through the Launcher JNI bridge in `app/src/main/cpp`.
- Player retains the page-aligned IAMF Tools decoder and the Fraunhofer MPEG-H
  decoder. Their source and redistributable notices accompany the app.
- Other licenses include [SMBJ](https://github.com/hierynomus/smbj), Apache 2.0,
  [JSch](https://github.com/mwiede/jsch), BSD style, and
  [Commons Net](https://github.com/apache/commons-net), Apache 2.0.

`app/proguard-rules.pro` preserves JNI classes, the decoder extension entry
points, and the player proxy used for switching cores. The APK audit checks ARM
ABI inventory, dependency linkage, JNI log redaction and arm64 16 KiB ELF
alignment. It rejects the separate unaligned IAMF library from Launcher's AAR.

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest
python3 scripts/verify-player-native.py --apk app/build/outputs/apk/debug/app-debug.apk
```

## Limits that still require device acceptance

Skip markers are derived locally from named chapters; no marker service is contacted.
VVC/H.266 routing uses the
bundled compatibility decoder. Support and output still require device testing.

Compilation, JVM fixtures and ELF inspection do not prove actual hardware decoding,
HDR/color accuracy, HDMI passthrough, surface recreation, D-pad behavior or projector
performance. Test the matrix on both capable and constrained TV devices, including
server multipart transitions, receiver changes, USB providers and real network shares.
There is no “all formats” guarantee: DRM/provider licenses, unsupported Dolby Vision
layers, HDMI limits and CPU/GPU capacity remain real boundaries.

Media3 playback integrates the Launcher’s 1.8-compatible Java/JNI renderer and
Fraunhofer r3.0.2 for ARM64/ARM32 only. No new Maven artifact is required. The
complete unmodified Fraunhofer source archive, full license, native checksums,
rebuild steps and wrapper changes are recorded in
[the MPEG-H native directory](app/native/mpegh/README.md). The Media3 player
can decode supported unencrypted MPEG-H to stereo PCM. Software preference
changes renderer priority instead of
forcing FFmpeg for every audio stream, so it retains MPEG-H and device-only AC-4
fallbacks. TV decoders only continues to exclude software extensions. AC-4 still
requires device support; no software AC-4 decoder is bundled. Media3 also
supports unencrypted IAMF tracks in MP4 using Opus, FLAC or PCM. AAC-based IAMF,
and encrypted IAMF are excluded. Source, licenses
and rebuild instructions are in [the IAMF native directory](app/native/iamf/README.md).

Both native manifests pin the Media3 version used for the Java/JNI adapters. The
Android pre-build checks reject a mismatched pin. When upgrading Media3, review
the adapter changes against the pinned source, rebuild the corresponding ARM
libraries, and refresh their manifests using the linked rebuild instructions.
Full playback statistics show Media3's active audio decoder separately from its
video decoder. When the output is confirmed as passthrough, the audio decoder
row reports passthrough.

Compatibility uses the same standalone IAMF and MPEG-H decoders for clear,
seekable local MP4 files on ARM. It prepares a temporary 16-bit PCM track before
mpv starts, then lets mpv handle playback, seeking and audio timing. MPEG-H
outputs stereo. IAMF requires a supported mono or stereo output from the selected
mix. This is decoded PCM output, with no immersive HDMI passthrough. The
temporary file is unlinked before audio is written and released with playback.
Streaming, multipart titles, encrypted and private media, and sessions with a
separate external audio source stay on their existing paths. Device-decoders-only
mode disables this conversion. In mixed-codec files, conventional audio remains
the default in Compatibility. To keep a particular IAMF or MPEG-H track in a mixed
file, select it in Media3 before switching to Compatibility.

Software HDR
preservation/tone mapping is not advertised as equivalent to the TV's HDR pipeline.
Ember now replaces the pinned libmpv filter library with a selective FFmpeg 9.0.2
build containing BWDIF/YADIF, scale/format, audio compression and the existing buffer filters. Both ARM
ABIs retain private SONAMEs, symbol compatibility and 16 KiB alignment. Source,
checksums and rebuild/verification steps are in
[the native filter directory](app/native/ffmpeg-filters/README.md). mpv
playback exposes Off (default), Automatic and Always deinterlacing. Automatic uses
frame flags; the decoder-copy path makes CPU filter inputs readable. Progressive
frames bypass the automatic filter, although enabled copying can still add cost.
Host tests cover field order/frame counts and combing; real HDR/interlaced and
device performance acceptance is still required.
Playback uses foreground video and picture-in-picture.

Library indexing uses [SQLCipher for Android 4.20.0](https://github.com/sqlcipher/sqlcipher-android)
with AndroidX SQLite 2.7.0. Its BSD license is included in About. The database key stays
in the Keystore-backed secret store; the index can be rebuilt from saved folder grants.
Clip export uses Media3 Transformer 1.8.0, under the same Apache 2.0 license as Media3.
Release packaging continues to include ARM64 and ARM32 only.

Direct FAT32 USB browsing uses [libaums core 0.10.0](https://github.com/magnusja/libaums),
under Apache 2.0. No raw NTFS/exFAT driver is bundled.
Optional Google Cast uses `com.google.android.gms:play-services-cast-framework:23.0.0`
and its matching Cast dependency. It is initialized only from the receiver screen;
saved-session resume, automatic reconnection and the SDK media notification are disabled.
The app owns the selected source, temporary relay, media notification and cleanup.
See [Google Cast terms](https://developers.google.com/cast/docs/terms) and
[Android SDK terms](https://developer.android.com/studio/terms.html).
DLNA discovery and controls use the app’s own local UDP/HTTP/XML implementation.

## GPU picture processing

Media3's existing `media3-effect` dependency (1.8.0, already included through
`media3-transformer`) supplies the Media3 engine's Lanczos resampler and colour
adjustments. Ember's small gamma/detail pass is in `StandardPictureEffects.kt`.
These effects use the existing GPU renderer; they do not add another decoder.

The mpv engine bundles the unmodified MIT-licensed
[Anime4K CNN x2 small shader](https://github.com/bloc97/Anime4K/blob/28535a4aff3deb55707a36c2f2d05009e0cb7fb3/glsl/Upscale/Anime4K_Upscale_CNN_x2_S.glsl).
It is stored as `app/src/main/assets/shaders/fast-upscale.glsl`, SHA256
`4c53ec2e287908f7ee7bcb266b0170421626d663576468b7d7dafc62962649a4`.
The complete upstream copyright and MIT license remain in its header and in
`app/src/main/assets/licenses/Anime4K-MIT.txt`, also available in the app's Legal section.
The source was not modified. An ordinary app build packages the shader without
an external toolchain, account or runtime download. Its upstream condition only
runs the enlargement passes above 1.2× in both output dimensions.

Picture enhancement is enabled by default and can be disabled in Settings >
Picture enhancement or Player options > Video. The master switch bypasses the
extra processing; colour controls start neutral. HDR/Dolby Vision, protected and
tunneled Media3 playback retain their supported renderer path. A Media3 GPU
processing failure retries the current video without effects, keeping the saved
preference and playback position.


mpv Automatic rendering starts with the bundled `gpu-next` renderer. Stable GPU
explicitly selects `gpu`. Renderer initialization or playback failure can trigger
one recovery to `gpu`; only a user renderer selection resets that recovery.
Audio-only sessions do not perform video renderer recovery. This policy applies
to the mpv core. Picture-processing preferences and HDR conversion controls keep
their existing settings. HDR conversion uses the selected renderer's colour
pipeline, with automatic output settings restored when conversion is disabled,
bypassed or not applicable.
SDR colour/detail effects remain separate from HDR output conversion.


## Output metadata and night listening

Experimental SDR-to-HDR expansion uses the already bundled `gpu-next` renderer
and libplacebo inverse tone mapping. It adds no AI model, runtime service or
shader download and is disabled initially. It requires a reported HDR10 display
and confirmed Android BT.2020/PQ producer metadata on a separately signaled
surface. Unsupported displays and TextureView output bypass conversion. Output
metadata does not establish a television's active HDR mode, panel luminance,
10-bit framebuffer or reconstruction of source detail. Dolby Vision FEL and RPU
processing are not advertised as verified by Ember.

Ember's small `libember_surface.so` bridge uses public Android native-window APIs.
It saves and restores each surface's original data space. Its GPL source, pinned
NDK/API settings, checksums and rebuild instructions are in
[the surface metadata directory](app/native/hdr-surface/README.md). Only ARM64 and
ARM32 binaries are packaged, both with 16 KiB ELF load-segment alignment. Gradle
checks source/binary hashes and architectures before packaging; an ordinary
build uses the included binaries and requires no new NDK installation.

Night listening uses Ember's linked-channel PCM compressor on Media3 playback
and the existing FFmpeg `acompressor` filter on mpv playback. The
selective filter build now enables that filter; its complete source, provenance
and rebuild instructions remain in the native filter directory. No Maven
version changes are required. Encoded passthrough is not compressed.


## Adaptive application interface

The existing Compose BOM 2026.09.00 pins AndroidX Material 3 to 1.4.0. Touch
screens use its buttons, switches, text fields, tabs, state layers and color roles.
The existing TV Material 1.1.0 remains the remote-control component family.
Both use Ember Player's shared palette. These are local UI libraries under the
existing AndroidX Apache 2.0 license; they add no runtime service or account.
The application mark and banner are original Ember vector artwork.
