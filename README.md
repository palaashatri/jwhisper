# JWhisper

JWhisper is a **Java 17+ local Whisper transcription runtime** built on ONNX Runtime. It ships a **Swing desktop app** and a **headless CLI**, both on a UI-independent JVM transcription core. **Audio stays local.** Models are downloaded once into `~/.jwhisper/models`.

<p align="center">
  <img width="320" alt="JWhisper wordmark" src="assets/brand/wordmark.png" />
</p>

<p align="center">
  <img width="860" alt="JWhisper desktop app showing SRT subtitle transcription" src="assets/screenshots/desktop-dark-srt.png" />
</p>

## Download v1.0

Self-contained apps (bundled Java runtime) for **Windows, Linux, and macOS** — **macOS DMG included**. No Java install needed. **Requires `ffmpeg` on `PATH`.**

**→ [Downloads & checksums](docs/downloads.md)** · [GitHub Releases v1.0](https://github.com/palaashatri/jwhisper/releases/tag/v1.0)

```sh
# macOS
brew install ffmpeg        # then open JWhisper.dmg, drag JWhisper.app to Applications
```

## Quick start

- **Prebuilt:** see [Getting started](docs/getting-started.md).
- **From source:** `./run.sh` (desktop) — needs Java 17+ and `ffmpeg`.
- **CLI:** `./gradlew "-PjwhisperRuntime=cpu" cli --args="recording.mp3 --model tiny.en --download-model"`

## Features

Local Whisper ONNX transcription (greedy/beam, temperature fallback, long-form seeking, prompts); language auto-detect + translate; **TXT/SRT/VTT/JSON**; single + batch; audio + video via `ffmpeg`; first-run `tiny.en`; model manager with pinned, SHA-256-verified downloads; CPU / Apple-CoreML / CUDA runtime variants; Obsidian Dark + Pearl Light; keyboard navigation; `jpackage` app images + macOS DMG. **Full list: [docs/features.md](docs/features.md).**

## Build & package

```sh
./run.sh build | test | jar | package | clean
./gradlew "-PjwhisperRuntime=cpu" fatJar            # cpu | apple | gpu
./gradlew "-PjwhisperRuntime=cpu" packageAppImage   # self-contained app image
./gradlew "-PjwhisperRuntime=cpu" packageDmg        # macOS DMG
```

Gradle 9.8.2 wrapper checked in. Details: [docs/building.md](docs/building.md).

## Release pipeline

`.github/workflows/release.yml` builds + tests on Windows/Linux/macOS, packages app images, builds macOS DMGs, and on `v*` tags publishes a **GitHub Release** with artifacts + `SHA256SUMS`. Tag **`v1.0`** is the 1.0 release. See [docs](docs/).

## CI

`.github/workflows/build-jars.yml`: CPU on Windows/Linux/macOS × JDK 17/25, Apple + CUDA variants, CLI smoke checks, end-to-end `tiny.en` transcription of OpenAI Whisper's JFK fixture (TXT + SRT).

## Documentation

[Docs index](docs/README.md) · [Downloads](docs/downloads.md) · [Getting started](docs/getting-started.md) · [Usage](docs/usage.md) · [Features](docs/features.md) · [Building](docs/building.md)
