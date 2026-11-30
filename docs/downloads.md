# Downloads — JWhisper v1.0

Prebuilt, self-contained app images for **v1.0** (`1.0.0`). Each download bundles a Java 17 runtime; you do **not** need to install Java separately. Audio stays local.

**Requirement:** [`ffmpeg`](https://ffmpeg.org/) on your `PATH` for audio/video input.
See [Getting started](getting-started.md) for install instructions per platform.

Release page: <https://github.com/palaashatri/jwhisper/releases/tag/v1.0>
Latest release: <https://github.com/palaashatri/jwhisper/releases/latest>

## Windows

| Platform | File | Contains |
| --- | --- | --- |
| Windows x64 (CPU) | [jwhisper-1.0.0-windows-x64-cpu.zip](https://github.com/palaashatri/jwhisper/releases/download/v1.0/jwhisper-1.0.0-windows-x64-cpu.zip) | `JWhisper\` app image with native `JWhisper.exe` + bundled JRE |

Extract the zip and run `JWhisper\JWhisper.exe`. No installer is provided; apps are **not code-signed**.

## Linux

| Platform | File | Contains |
| --- | --- | --- |
| Linux x64 (CPU) | [jwhisper-1.0.0-linux-x64-cpu.zip](https://github.com/palaashatri/jwhisper/releases/download/v1.0/jwhisper-1.0.0-linux-x64-cpu.zip) | `JWhisper/` app image with native launcher `JWhisper/bin/JWhisper` + bundled JRE |
| Linux x64 (CUDA-oriented GPU) | [jwhisper-1.0.0-linux-x64-cuda.zip](https://github.com/palaashatri/jwhisper/releases/download/v1.0/jwhisper-1.0.0-linux-x64-cuda.zip) | `JWhisper/` app image using the ONNX Runtime GPU artifact; needs a working CUDA setup |

Extract the zip, `chmod +x JWhisper/bin/JWhisper` if needed, and run `JWhisper/bin/JWhisper`.

## macOS

| Platform | File | Contains |
| --- | --- | --- |
| macOS (CPU) | [jwhisper-1.0.0-macos-cpu.dmg](https://github.com/palaashatri/jwhisper/releases/download/v1.0/jwhisper-1.0.0-macos-cpu.dmg) | `JWhisper.app` (CPU runtime) disk image |
| macOS (CPU, zip) | [jwhisper-1.0.0-macos-cpu.zip](https://github.com/palaashatri/jwhisper/releases/download/v1.0/jwhisper-1.0.0-macos-cpu.zip) | `JWhisper.app` (CPU runtime) |
| Apple Silicon (CoreML-oriented) | [jwhisper-1.0.0-macos-apple-coreml.dmg](https://github.com/palaashatri/jwhisper/releases/download/v1.0/jwhisper-1.0.0-macos-apple-coreml.dmg) | `JWhisper.app` (Apple/CoreML runtime) disk image |
| Apple Silicon (CoreML, zip) | [jwhisper-1.0.0-macos-apple-coreml.zip](https://github.com/palaashatri/jwhisper/releases/download/v1.0/jwhisper-1.0.0-macos-apple-coreml.zip) | `JWhisper.app` (Apple/CoreML runtime) |

**Is DMG good?** Yes — open the `.dmg` and drag `JWhisper.app` into `Applications`. DMGs are provided for macOS; zip app images are also included.

macOS apps are **not code-signed or notarized**. On first launch macOS may block it: right-click `JWhisper.app` → **Open**, or allow it in **System Settings → Privacy & Security**.

## Verify checksums

Every release includes `SHA256SUMS`. On macOS/Linux:

```sh
sha256sum --check SHA256SUMS
```

Download `SHA256SUMS` alongside the files you fetched, keeping the original filenames.

## Build it yourself

See [Building from source](building.md) to produce the same artifacts locally, or run the `Release` GitHub Actions workflow.
