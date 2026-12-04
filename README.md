# FretFlow Android

A native Android five-lane guitar rhythm-game foundation built with Kotlin and Canvas. The app is locked to landscape and includes two touch-control layouts:

- **PS-style pads** — five round, color-matched fret buttons.
- **Fret keys** — five wide rectangular keys aligned with green, red, yellow, blue, and orange lanes.

## Importing Guitar Hero II charts

The APK does not contain a PS2 disc image or commercial songs. Large game files do not belong in this source repository. Instead, use the Android file picker to load chart/audio files from storage on the phone:

1. From a legally owned Guitar Hero II PS2 disc copy, extract the game archive on a PC using a compatible ARK tool such as [ARK Expander](https://github.com/malictus/arkexpander) or [Mackiloha](https://github.com/PikminGuts92/Mackiloha).
2. GH2 guitar charts are MIDI. Select the extracted `notes.mid` file with **IMPORT GH2 MIDI**.
3. GH2 PS2 audio is stored in multichannel VGS/PS2 ADPCM. Convert the relevant song audio to a phone-supported `.ogg`, `.wav`, or `.mp3` file on a PC using a suitable GH2 audio toolchain, then select it with **IMPORT AUDIO**.
4. Pick one of the two touch layouts and tap **PLAY**.

The MIDI reader maps the documented GH2 five-fret note ranges to Easy, Medium, Hard, and Expert lanes. The current UI selects Expert when present, otherwise the highest available difficulty. Audio and chart are selected separately; precise track offset calibration and VGS decoding inside the APK remain future work.

## File format research

- GH2 stores its disc data in an ARK container with an HDR index. Models/menus/textures use Milo data; scripts use DTB/DTA; audio uses interleaved VGS; guitar charts use MIDI.
- Reference: [GH2 Deluxe format/tooling notes](https://github.com/Milohax-archive/Guitar-Hero-II-Deluxe/blob/2.0/modding.txt)
- Reference: [GH2 MIDI guitar note mapping](https://thenathannator.github.io/GuitarGame_ChartFormats/Implementation-Specific/Guitar-Hero-1-and-2/MIDI-Tracks/Guitar/)
- Reference: [ARK Expander](https://github.com/malictus/arkexpander)

## Current native features

- Native Android app; no WebView and no PS2 emulator.
- File picker import for GH2 `.mid` chart and external audio.
- Five-lane highway, score, combo, accuracy, misses, and results.
- Two touch layouts and a separate Strum button.
- Original synthesized demo track for testing when no chart has been imported.

## Scope and legal note

This is not a direct port of the original PS2 executable and does not redistribute Guitar Hero II code, disc images, songs, textures, character models, or other commercial game assets. A faithful direct port would require a substantial clean-room engine reimplementation plus licensed/owned source assets. The app currently reuses the documented GH2 MIDI chart layout as an import format.
## Build

Pushes to `main` and manual workflow runs build a debug APK with GitHub Actions. Download the artifact named **FretFlow-debug-apk** from the successful run.
