# Getting started

## 1. Install `ffmpeg`

JWhisper uses `ffmpeg` to decode and resample audio/video. It is **not** bundled.

- **macOS:** `brew install ffmpeg`
- **Windows:** install [ffmpeg](https://ffmpeg.org/download.html) and add it to `PATH`
- **Linux:** `sudo apt-get install ffmpeg` (Debian/Ubuntu) or your distro's equivalent

Verify with `ffmpeg -version`.

## 2. Download JWhisper v1.0

Grab a prebuilt app for your platform from [Downloads](downloads.md). A Java 17 runtime is bundled; you don't need to install Java.

- **Windows:** extract `jwhisper-1.1.0-windows-x64-cpu.zip`, run `JWhisper\JWhisper.exe`.
- **macOS:** open the `.dmg`, drag `JWhisper.app` to `Applications`. First launch: right-click → **Open** (apps are unsigned).
- **Linux:** extract the zip, run `JWhisper/bin/JWhisper`.

## 3. First run

On first launch the desktop app automatically downloads the `tiny.en` Whisper model into `~/.jwhisper/models`. Wait for the one-time download to finish, then:

1. Click **Open** (or press `Cmd/Ctrl+O`) and pick an audio or video file
   (`wav`, `mp3`, `m4a`, `flac`, `ogg`, `aac`, `opus`, `wma`, `aiff`, `aif`, `caf`, `mp4`, `mkv`, `mov`, `webm`, `avi`, `m4v`).
2. Choose a model, language, and task (`transcribe` or `translate`).
3. Start transcription.
4. Save the result as `TXT`, `SRT`, `VTT`, or `JSON` (`Cmd/Ctrl+S`).

Models are downloaded once and reused. Use the **Model Manager** dialog to download/cancel/delete models and pick a default. Catalog models are pinned to immutable revisions and verified with SHA-256.

## 4. No GUI? Use the CLI

If you run from source, or use the app image's bundled runtime, you can run the headless CLI. From a source checkout:

```sh
./gradlew "-PjwhisperRuntime=cpu" cli --args="recording.mp3 --model tiny.en --download-model --output recording.txt"
```

See [Usage → CLI](usage.md#cli) for all flags.

## Troubleshooting

- **No audio / ffmpeg error:** ensure `ffmpeg` is on `PATH` (`ffmpeg -version`).
- **Model download stalls:** interrupted `.download` files are kept; retry to resume when the server supports HTTP Range.
- **macOS "app is damaged / unidentified developer":** right-click → **Open**, or `xattr -dr com.apple.quarantine JWhisper.app`.
- **Windows SmartScreen:** choose **More info → Run anyway** (app is unsigned).

Next: [Usage](usage.md) · [Features](features.md) · [Building from source](building.md)
