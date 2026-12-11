# Usage

## Desktop app

Launch `JWhisper` (or `./run.sh` from source). `ffmpeg` is looked up on `PATH` and in common install locations; **File > Locate ffmpeg...** or `JWHISPER_FFMPEG` overrides it.

### Single file

- `Cmd/Ctrl+O` open; pick an audio/video file.
- Choose model, language (or auto-detect), task `transcribe`/`translate`.
- Save `Cmd/Ctrl+S` as `TXT`/`SRT`/`VTT`/`JSON`; switch format live (edits preserved).

### Batch

- Queue multiple files or a folder; per-file and combined batch views.
- `Save each...` exports one file per input; a failed input is reported and the rest continue.

### Review and record

- **Review audio** lists segments; click one (or press Enter) to hear it.
- **Record** captures the microphone, then transcribes the recording.
- **Skip silence** runs voice activity detection first.

### Keyboard

`Cmd/Ctrl+O`, `Cmd/Ctrl+,` (settings), `Cmd/Ctrl+S`, `Cmd/Ctrl+1..4`, `Cmd/Ctrl+Shift+T` (theme), `Esc`.
Obsidian Dark / Pearl Light themes; macOS appearance auto-detection.

### Runtime variant

- CPU (all platforms), Apple/CoreML-oriented (Apple Silicon macOS), CUDA-oriented GPU (Linux x64 build + working CUDA).
- `JWHISPER_PROVIDER=cpu|coreml|cuda|tensorrt|rocm`, `JWHISPER_DEVICE_ID=0`, `JWHISPER_PROVIDER_FALLBACK=true`.

## CLI

Headless transcription via `com.jwhisper.cli.JWhisperCli`. From source:

```sh
./gradlew "-PjwhisperRuntime=cpu" cli --args="<args>"
```

### Diagnostics & catalog

```sh
./gradlew "-PjwhisperRuntime=cpu" cli --args="--diagnostics"
./gradlew "-PjwhisperRuntime=cpu" cli --args="--list-models"
```

### Transcribe

```sh
# use an installed model
./gradlew "-PjwhisperRuntime=cpu" cli --args="recording.mp3 --model tiny.en"

# download model if missing, write SRT (format inferred from extension or --format)
./gradlew "-PjwhisperRuntime=cpu" cli --args="interview.mp4 --model tiny.en --download-model --output interview.srt"

# multilingual + translate to English + beam search + initial prompt + VTT
./gradlew "-PjwhisperRuntime=cpu" cli --args="speech.mp3 --model medium --language fr --translate --beam-size 3 --format vtt --output speech.en.vtt --download-model"

# batch a directory tree into an output directory
./gradlew "-PjwhisperRuntime=cpu" cli --args="recordings/ --model tiny.en --format srt --output-dir subtitles/"
```

Run `--help` for all flags: `--language`, `--task`, `--translate`, `--beam-size`, `--timestamps`, `--no-timestamps`, `--prompt`, `--vad`, `--keep-going`, `--format`, `--output`, `--output-dir`, `--provider`, `--device-id`, `--provider-fallback`, `--no-provider-fallback`, `--list-models`, `--diagnostics`, `--quiet`.

Accepted inputs: common audio formats plus `mp4`, `mkv`, `mov`, `webm`, `avi`, `m4v`. `ffmpeg` extracts/resamples to mono 16 kHz.

## Models

Stored in `~/.jwhisper/models`. Catalog (`--list-models`):

- `tiny.en` (268 MB), `base.en` (489 MB), `small.en` (1.5 GB) — English-only
- `medium` (4.7 GB), `large-v3` (6.2 GB), `large-v3-turbo` (3.9 GB) — multilingual + English translation
- Quantized: `tiny.en-int8` (44 MB), `base.en-int8` (80 MB), `small.en-int8` (252 MB), `large-v3-turbo-q4` (762 MB)

If `base.en`, `small.en` or `medium` was installed by v1.0, download it again to add the cached decoder; files already present are verified, not re-downloaded.

Pinned immutable Hugging Face revisions; SHA-256 verified; cancellable/resumable downloads.
