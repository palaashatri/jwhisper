# Building from source

## Requirements

- **Java 17 or newer.** `jpackage` (in JDK 17+) is used for self-contained app images.
- `ffmpeg` on `PATH` at **runtime** (not needed to build).
- Gradle 9.8.2 wrapper is checked in (`./gradlew` / `gradlew.bat`); no global Gradle needed.

## Build & test

```sh
./run.sh build          # or ./gradlew build
./run.sh test           # or ./gradlew test
./gradlew "-PjwhisperRuntime=cpu" clean test
```

## Runnable jar (fatJar)

```sh
./gradlew "-PjwhisperRuntime=cpu" fatJar      # cpu | apple | gpu
java -jar build/libs/jwhisper-1.0.0-cpu-all.jar
```

## Self-contained app image (jpackage)

```sh
./gradlew "-PjwhisperRuntime=cpu" packageAppImage
```

Output: `build/package/JWhisper.app` (macOS), `build/package/JWhisper` (Linux/Windows).

### macOS DMG

```sh
./gradlew "-PjwhisperRuntime=cpu" packageDmg      # macOS only
```

Output: `build/distributions/JWhisper-1.0.0.dmg`.

## Runtime variant

`-PjwhisperRuntime=cpu|apple|gpu` or `JWHISPER_RUNTIME`. `apple`/`gpu` use ONNX Runtime CoreML/CUDA artifacts where available; successful compilation is not proof of accelerated inference on hardware.

## Release pipeline

`.github/workflows/release.yml` (`Release`) builds & tests on each platform, packages app images, builds macOS DMGs, and on `v*` tags publishes a GitHub Release with archives + `SHA256SUMS`. Trigger on tag push or `workflow_dispatch`.

See [Downloads](downloads.md).
