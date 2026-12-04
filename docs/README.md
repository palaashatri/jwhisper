# JWhisper documentation

JWhisper is a Java 17+ local Whisper transcription runtime built on ONNX Runtime. It ships a Swing desktop application and a headless CLI. Audio stays on your machine; model files are downloaded once into `~/.jwhisper/models`.

## Contents

- [Downloads (v1.0)](downloads.md) — prebuilt Windows, Linux, and macOS apps + checksums.
- [Getting started](getting-started.md) — install, first run, transcribe your first file.
- [Usage](usage.md) — desktop workflow and full CLI reference.
- [Features (v1.0)](features.md) — what JWhisper 1.0 does.
- [Readiness ledger](status.md) — v1.0 scope with verification evidence.
- [Building from source](building.md) — build, test, package, runtime variants.

## At a glance

- **Desktop app** for Windows / Linux / macOS (self-contained, bundles a Java runtime).
- **Headless CLI** (`com.jwhisper.cli.JWhisperCli`) for scripting and servers.
- Local transcription; no network needed after models are downloaded.
- `ffmpeg` must be on `PATH` for audio/video input.

Back to the [project README](../README.md).
