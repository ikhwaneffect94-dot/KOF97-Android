# FretFlow Android

A native Android five-lane guitar rhythm-game foundation written in Kotlin and Android Canvas. The screen is locked to landscape and offers two touch layouts:

- **PS-style pads** — five round fret buttons.
- **Fret keys** — five long color-coded keys (green, red, yellow, blue, orange).

## PS2 disc-image picker status

The `feature/gh2-iso-picker` branch adds a landscape-screen **PILIH ISO PS2** action. It opens Android's Storage Access Framework picker for user-owned `.iso`, `.bin`, `.chd`, or `.cue` files and persists the selected document URI permission and filename. The picker deliberately does not copy the disc image into the repository or app cache.

**Important:** this is only the Android file-selection/persistence foundation. A PS2 emulator core and its native ARM64/JNI rendering, audio, and controller integration are not included yet. Selecting an image does not boot Guitar Hero II. Do not treat this branch as a playable PS2 emulator build.

## Importing Guitar Hero II PS2 data without uploading a disc image

The repository and APK do not contain an ISO, ARK archive, commercial songs, character models, or game textures. Keep your own disc image and extracted files on your PC/phone storage; the Android file picker loads only the chart and song audio that you choose.

1. From a disc copy you are legally entitled to use, extract the main ARK/HDR archive on a PC with a GH-compatible tool. The current Mackiloha project includes Ark Helper; ARK Expander is another historical option.
2. Locate the MIDI chart file (commonly named `notes.mid`) for the song and use **IMPORT GH2 MIDI**.
3. Locate the matching VGS song file and use **IMPORT VGS / AUDIO**. FretFlow includes an initial native VGS-to-WAV decoder for the Harmonix `VgS!` container. MP3/OGG/WAV can also be selected through the same button.
4. Select a difficulty. Adjust sync in 25 ms increments when necessary, choose either controller layout, then press **PLAY**.
5. During play, hold the required fret button(s) and tap **STRUM**.

The MIDI reader uses the GH1/GH2 five-fret ranges (Easy 60-64, Medium 72-76, Hard 84-88, Expert 96-100), tempo events, and note-off events for sustain lengths. The chart and audio are imported independently so a large disc image never needs to be copied to GitHub.

## VGS support notes

GH2 PS2 audio is stored in Harmonix VGS, a multichannel stream of PS2 ADPCM frames. The Android decoder reads the VgS! header, reads channel frame counts, decodes each 16-byte / 28-sample PS-ADPCM frame, mixes the streams to stereo PCM, and writes a temporary WAV to the app cache. The WAV is not added to the repository. Some songs may require a different stem mix or manual sync adjustment.

## Research references

- [GH2 Deluxe file-format and tool notes](https://github.com/Milohax-archive/Guitar-Hero-II-Deluxe/blob/2.0/modding.txt) — ARK/HDR, Milo, DTB/DTA, VGS audio and MIDI charts.
- [GH1/GH2 guitar MIDI track mapping](https://thenathannator.github.io/GuitarGame_ChartFormats/Implementation-Specific/Guitar-Hero-1-and-2/MIDI-Tracks/Guitar/) — guitar tracks and lane/difficulty note numbers.
- [Mackiloha](https://github.com/PikminGuts92/Mackiloha) — Ark Helper extraction/repacking tooling.
- [Onyx Music Game Toolkit](https://onyxite.org/toolkit/readme.html) — GH PS2 chart/song preparation and VGS format support.
- [vgmstream VGS reader](https://github.com/vgmstream/vgmstream/blob/master/src/meta/vgs.c) — public reference for the Harmonix VGS header and channel metadata.
- [vgmstream VGS blocked layout](https://github.com/vgmstream/vgmstream/blob/master/src/layout/blocked_vgs.c) and [PS-ADPCM decoder](https://github.com/vgmstream/vgmstream/blob/master/src/coding/psx_decoder.c).

## Current build features

- Native Kotlin/Canvas Android app; no WebView and no PS2 emulator.
- Android SAF picker foundation for PS2 disc-image selection (not a bootable emulator).
- File picker for GH1/GH2 MIDI chart and VGS, WAV, OGG, or MP3 audio.
- Difficulty selection, tempo mapping, sustain-note rendering and sync offset control.
- Five-lane note highway, score, combo, accuracy, misses, and results.
- Two touch layouts and separate Strum control.
- Original synthesized demo track for testing without imported files.

## Scope

This is not yet a direct port of the PS2 executable/engine or its 3D presentation. It is a native five-fret chart player with a GH2 MIDI reader and an initial VGS audio path. It does not redistribute commercial game code or content.

## Build

Pushes to `main` and manual workflow runs build a debug APK with GitHub Actions. Download the artifact named **FretFlow-debug-apk** from the successful run.
