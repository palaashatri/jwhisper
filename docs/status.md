# JWhisper v1.0 — readiness ledger

This is the live completion ledger for the v1.0 scope described in
[features.md](features.md). A row is **done** only when the capability is
reachable by a user and covered by a test or a release artifact.

Verified 2026-12-02 on Windows 11 with JDK 17.0.21 and the checked-in
Gradle 9.8.2 wrapper.

| Area | Status | Evidence |
|---|---|---|
| Whisper ONNX core (greedy/beam, temperature fallback, long-form seeking, prompts) | done | `src/main/java/com/jwhisper/transcribe`, `src/test/java/com/jwhisper/transcribe` |
| Language detection, translate→English, English-only guards | done | transcription tests |
| Local-only storage under `~/.jwhisper/models` | done | model package + model-manager tests |
| TXT / SRT / VTT / JSON export and live format switching | done | `export` tests |
| Single-file and batch/folder transcription (desktop + CLI `--output-dir`) | done | `AudioInputAgent`, batch tests |
| Audio and video input via `ffmpeg` | done | media validation tests; JFK end-to-end CI job |
| First-run `tiny.en`, model manager, resumable SHA-256-verified downloads | done | `model` tests, CI smoke jobs |
| CPU / CoreML / CUDA runtime variants + EP override | done | Gradle variants and `docs/building.md` |
| Obsidian Dark / Pearl Light, macOS appearance, keyboard navigation, `--diagnostics` | done | `ui` tests |
| Brand icon in window, taskbar/dock, app image and DMG | done | `BuildProfile`/`AppIcons`, `build.gradle` jpackage `--icon` |
| Self-contained app images and macOS DMG | done | `packageAppImage`, `packageDmg`; v1.0 GitHub Release |
| Release workflow with per-platform archives + `SHA256SUMS` | done | `.github/workflows/release.yml` |
| CI on Windows/Linux/macOS, JDK 17/25, CPU/Apple/CUDA jars, CLI smoke and JFK transcription | done | `.github/workflows/build-jars.yml` |

## Local verification

```sh
./gradlew test
# BUILD SUCCESSFUL

./gradlew "-PjwhisperRuntime=cpu" fatJar
```

## Deliberately out of the v1.0 ledger

These are listed in [features.md](features.md) as **Not in v1.0** and are not
completion criteria for this release: code signing/notarization, a Windows
installer, bundling `ffmpeg`, live dictation, and accelerated-performance
guarantees.
