# JWhisper v1.0 — features

## Transcription core

- Local Whisper ONNX transcription (greedy + beam-search decoding, temperature fallback, timestamp-based long-form seeking, initial prompts).
- Optional voice activity detection (bundled Silero VAD) to skip silence; KV-cached decoding.
- Language selection / auto-detection; `transcribe` and `translate`→English; English-only model guards.
- UI-independent JVM core shared by desktop app and CLI.

## Formats & I/O

- Export `TXT`, `SRT`, `VTT`, `JSON`; format inference + live switching with edit preservation.
- Subtitle cues wrapped to two lines of 42 characters and split when long.
- Single-file and batch (multi-file / folder) transcription; CLI `--output-dir`; desktop queue + combined views + `Save each...`; a failed file does not stop the desktop queue (CLI: `--keep-going`).
- Audio + video input (`wav`, `mp3`, `m4a`, `flac`, `ogg`, `aac`, `opus`, `wma`, `aiff`, `aif`, `caf`, `mp4`, `mkv`, `mov`, `webm`, `avi`, `m4v`) via `ffmpeg`.

## Desktop app (Swing)

- Automatic first-run `tiny.en` setup.
- Segment review with playback and click-to-seek; microphone recording (saved in `~/.jwhisper/recordings`).
- `ffmpeg` found on `PATH` or in common install locations, or chosen with **File > Locate ffmpeg...**.
- **Model Manager:** background downloads, cancellation, delete, default-model selection.
- Obsidian Dark / Pearl Light themes; macOS appearance detection; persisted toggle.
- Cross-platform app icons; full keyboard navigation; `--diagnostics`.

## Runtime & acceleration

- **CPU** (always baseline), **Apple/CoreML-oriented**, **CUDA-oriented GPU** builds.
- Execution-provider overrides (`cpu`, `coreml`, `cuda`, `tensorrt`, `rocm`) + optional fallback; `JWHISPER_DEVICE_ID`.
- Cooperative + native ONNX Runtime cancellation.

## Models

- Revision-pinned catalog; SHA-256 verification; cancellable/resumable downloads; `~/.jwhisper/models`.
- `tiny.en`, `base.en`, `small.en`, `medium`, `large-v3`, `large-v3-turbo`.
- Quantized: `tiny.en-int8`, `base.en-int8`, `small.en-int8`, `large-v3-turbo-q4` (smaller downloads; not necessarily faster).

## Packaging & releases

- Self-contained `jpackage` app images per platform (bundled JRE).
- **v1.0 artifacts:** Windows `JWhisper.exe`, Linux `JWhisper` binary, macOS `JWhisper.app`, macOS **DMG**.
- GitHub Releases with per-platform archives + `SHA256SUMS`; release pipeline in `.github/workflows/release.yml`.
- `fatJar` runnable jars; CPU / Apple / GPU variants.
- Java 17+; `ffmpeg` required at runtime; Gradle 9.8.2 wrapper checked in.

## Not in v1.0

- No code signing / macOS notarization; no Windows installer; `ffmpeg` not bundled; no live dictation; no accelerated-performance guarantees (provider presence is runtime-dependent).

See [Downloads](downloads.md), [Usage](usage.md), [Building from source](building.md).
