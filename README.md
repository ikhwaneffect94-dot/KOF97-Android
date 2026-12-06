# Guitar Hero II — Native Android PS2 Player

FretFlow boots a user-selected PlayStation 2 disc image through the ARMSX2 / PCSX2-derived native ARM64 emulator core. It is an Android application, not a WebView and not a MIDI/chart-only imitation.

## Play

1. Install and open FretFlow on a supported Android ARM64 device.
2. Choose PILIH GAME ISO and select your own Guitar Hero II PS2 image (.iso, .bin, .chd, or .cue).
3. Choose PILIH BIOS PS2 and select a valid BIOS dumped from your own PS2 console. The app checks the BIOS before installing it into private app storage.
4. Choose either STIK PS2 or 5 FRET GUITAR.
5. Press JALANKAN GUITAR HERO II.

The selected game remains at its original storage location. Android grants read access to the selected document and the native core opens it through the document URI/file-descriptor bridge; the ISO is not copied into the repository or duplicated in app cache.

## Touch layouts

- STIK PS2: face buttons, L1/L2/R1/R2, Start/Select, and two analog sticks.
- 5 FRET GUITAR: five tall, simultaneous multi-touch fret keys (green, red, yellow, blue, orange), plus the whammy analog and Start/Select.

The fret layout uses the Guitar Hero II DualShock mapping: green=L2, red=L1, yellow=R1, blue=R2, orange=Cross. Select and Start send their normal PS2 pad inputs. The app sends actual PS2 controller input to the emulator core; it does not simulate note hits by reading a chart.

## Device requirements and known limitations

- Android 10 or later, ARM64 (arm64-v8a).
- The current ARMSX2 build target is for 4 KiB memory-page devices. Some newer Android devices using 16 KiB pages may not load this build.
- A valid PS2 BIOS dump from your own console is required. The APK and repository do not include a BIOS or any commercial game files.
- Performance and compatibility depend on the Android device, GPU driver, game image and BIOS. A successful APK compile does not guarantee every phone or every GH2 image will boot correctly. Verify gameplay on a physical device.

## Native core and licensing

- Emulator core: https://github.com/ARMSX2/ARMSX2 — an ARM64 PCSX2-derived PS2 emulator (GPL-3.0-or-later).
- Android integration reference: https://github.com/kiraponz/Ametrine — integrates ARMSX2 on Android and documents its NDK/CMake requirements.
- The relevant upstream source trees are included as Git submodules. Review their source and license notices before redistributing modified builds.
- The root LICENSE contains the GPLv3 text. This project does not bundle a PS2 BIOS, ISO, ARK archive, music, textures or other commercial Guitar Hero II assets.

## Build

The GitHub Actions workflow checks out the ARMSX2 and Ametrine source submodules, resolves the native shaderc dependencies, applies the Ametrine ARMSX2 patches and builds a debug APK for ARM64.

Download the FretFlow-PS2-ARM64-debug-apk artifact from a successful GitHub Actions run. The APK is a debug build; it has not been certified on every Android device.