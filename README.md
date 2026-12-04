# FretFlow Android

A native Android five-lane guitar rhythm game prototype built with Kotlin and Canvas. The app is locked to landscape and includes two touch-control layouts:

- **PS-style pads** — five round, color-matched fret buttons.
- **Fret keys** — five wide rectangular keys aligned with the green, red, yellow, blue, and orange lanes.

## Current build

- Native Android app; no WebView, emulator, or external game engine.
- A playable original demo chart with five lanes, timing windows, score, combo, accuracy, misses, and results.
- A synthesized original backing riff so the demo can be played without bundling commercial music.
- On-screen strum control plus direct-touch fret input.
- No Guitar Hero II executable, PS2 disc image, commercial audio, chart data, artwork, or other copyrighted game assets are included.

## Build

Pushes to `main` and manual workflow runs build a debug APK with GitHub Actions. Download the artifact named **FretFlow-debug-apk** from the successful run.

## Important scope note

This repository is now a clean native rhythm-game foundation inspired by five-lane guitar gameplay. It is **not yet a direct port of the PS2 release of Guitar Hero II**. A faithful port would require the original game's engine/source code and authorized game data, plus substantial PS2-format reverse-engineering. This project deliberately uses original demo content and does not package or distribute the commercial game.
