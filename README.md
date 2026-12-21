# JWhisper

JWhisper is a **Java 17+ local Whisper transcription runtime** built on ONNX Runtime. It ships a **Swing desktop app** and a **headless CLI**, both on a UI-independent JVM transcription core. **Audio stays local.** Models are downloaded once into `~/.jwhisper/models`.

![JWhisper desktop app showing SRT subtitle transcription](assets/screenshots/desktop-dark-srt.png)

![Model manager](assets/screenshots/model-manager-dark.png)

## Features

- Local Whisper ONNX transcription: greedy/beam search, temperature fallback, long-form seeking, prompts, optional Silero VAD and KV-cached decoding.
- Language selection / auto-detection, transcribe or translate to English, English-only model guards.
- Export **TXT / SRT / VTT / JSON**; single-file and batch (multi-file or folder) transcription with a desktop queue.
- Audio and video input via `ffmpeg` (wav, mp3, m4a, flac, ogg, aac, opus, wma, aiff, caf, mp4, mkv, mov, webm, avi, m4v).
- Swing desktop app: segment review with playback and click-to-seek, microphone recording, model manager, Obsidian Dark / Pearl Light themes, full keyboard navigation.
- CPU, Apple/CoreML and CUDA runtime variants; revision-pinned model catalog with SHA-256-verified, resumable downloads.

## Requirements

- Java 17+ (prebuilt apps bundle their own runtime)
- `ffmpeg` on `PATH` (or located from the app's **File > Locate ffmpeg...** menu)

## Install

Prebuilt self-contained apps for Windows, Linux and macOS (macOS DMG included) are on the [v1.0 Releases page](https://github.com/palaashatri/jwhisper/releases/tag/v1.0). See [Downloads & checksums](docs/downloads.md) and [Getting started](docs/getting-started.md).

## Build & Run

```sh
./run.sh                                           # run the desktop app from source
./run.sh build | test | jar | package | clean
./gradlew "-PjwhisperRuntime=cpu" fatJar            # cpu | apple | gpu
./gradlew "-PjwhisperRuntime=cpu" packageAppImage   # self-contained app image
./gradlew "-PjwhisperRuntime=cpu" packageDmg        # macOS DMG
```

Gradle 9.8.2 wrapper is checked in; see [Building from source](docs/building.md) for details.

## Usage

Transcribe a recording from the CLI (the model is downloaded on first use):

```sh
./gradlew "-PjwhisperRuntime=cpu" cli --args="recording.mp3 --model tiny.en --download-model"
```

In the desktop app, pick an audio/video file or record from the microphone, choose a model, review the segments, and export as TXT, SRT, VTT or JSON. Full desktop workflow and CLI reference: [Usage](docs/usage.md).
