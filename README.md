# JWhisper

![JWhisper desktop app showing SRT subtitle transcription](assets/screenshots/desktop-dark-srt.png)

## Build / Run / Install

Requires Java 17+ and `ffmpeg` on `PATH`.

Prebuilt self-contained apps (bundled Java runtime) for Windows, Linux and macOS are on the [v1.0 Releases page](https://github.com/palaashatri/jwhisper/releases/tag/v1.0) - see [Downloads & checksums](docs/downloads.md) and [Getting started](docs/getting-started.md).

From source, run the desktop app:

```sh
./run.sh
```

Build, test or package with the Gradle wrapper:

```sh
./run.sh build | test | jar | package | clean
```

Run the CLI:

```sh
./gradlew "-PjwhisperRuntime=cpu" cli --args="recording.mp3 --model tiny.en --download-model"
```
