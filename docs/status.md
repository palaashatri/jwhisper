# JWhisper v1.0 — readiness ledger

This is the live completion ledger for the v1.0 scope described in
[features.md](features.md). A row is **done** only when the capability is
reachable by a user and covered by a test or a release artifact. A row is
**partial** when the code is reachable but at least one listed behaviour has no
test or artifact; those behaviours are collected under
[Open gaps](#open-gaps).

Evidence was audited against the test tree on 2026-12-04 (36 tests in 10
classes). Three `JWhisperCliTest` tests skip themselves when
`DependencyAgent.checkStartupDependencies().canTranscribe()` is false; they ran
in the local re-verification and in CI.

| Area | Status | Evidence |
|---|---|---|
| Decoder setup, tokenization and feature extraction | done | `WhisperGenerationConfigTest` (2), `WhisperTokenizerTest`, `WhisperFeatureExtractorTest`. The CI job *Reference transcription / tiny.en / JFK* transcribes the 11 s fixture with the default `--beam-size 1` |
| Beam search (`--beam-size` > 1), temperature fallback, seeking across 30 s windows, `--prompt` | partial | Implemented in `whisper/WhisperOnnxEngine`. No test runs any of them, and the CI fixture fits in one window |
| Language detection (`--language auto`, the default) | partial | `whisper/WhisperOnnxEngine.detectLanguage`. Only option parsing is tested |
| Translate to English (`--task translate`, `--translate`) | partial | `WhisperGenerationConfigTest.buildsMultilingualLanguageTaskAndTimestampSequence` (task tokens); `JWhisperCliTest.parsesAllTranscriptionExportAndProviderFlags` and `rejectsUnsupportedTaskValuesDuringParsing` (parsing). No test performs a translation |
| English-only model guards | partial | CLI: `JWhisperCliTest.rejectsEnglishOnlyModelWithTranslationBeforeDownloading`. The desktop guard in `ui/MainWindow` has no test |
| Local-only storage under `~/.jwhisper/models` | partial | `platform/PlatformAgent` resolves the directory; `model/ModelStore` and `model/ModelManagerAgent` manage it. In the CI reference job the second run finds the model the first run downloaded. No unit test covers `ModelStore` or `ModelManagerAgent`; `ModelCatalogTest` checks catalog entries only |
| TXT / SRT / VTT / JSON export | done | `TranscriptionExporterTest` (4); `JWhisperCliTest.infersOutputFormatFromOutputExtensionAndEnablesTimestampsForSubtitles`, `rejectsNoTimestampsWhenSubtitleFormatRequested`. CI validates the TXT and SRT reference output |
| Live format switching in the desktop window | partial | Format selector and View-menu shortcuts in `ui/MainWindow`. No automated test |
| Single-file transcription (desktop + CLI `--output`) | done | `AudioInputAgentTest.droppedFilesUseTheFirstFileAndAddANote`; the CI reference job transcribes one file through the CLI to TXT and SRT |
| Batch/folder transcription (desktop + CLI `--output-dir`) | partial | `AudioInputAgentTest.collectsBatchMediaFromFilesAndNestedFoldersSkippingHiddenAndUnsupported` (input collection); `JWhisperCliTest.rejectsSingleOutputFileOrStdoutSubtitlesWithMultipleBatchInputs` (argument validation), `batchOutputDirectoryTargetAvoidsOverwritingExistingTranscriptsOnDisk` (output naming). No test or CI job transcribes more than one input, and a multi-file desktop drop uses only the first file |
| Audio input via `ffmpeg` | done | `AudioInputAgentTest.acceptsSupportedAudioExtensionsCaseInsensitively`, `rejectsUnsupportedFilesWithSimpleMessage`. The CI reference job decodes a FLAC through `audio/FfmpegAudioDecoder` |
| Video input via `ffmpeg` | partial | `AudioInputAgentTest.acceptsSupportedVideoExtensionsForFfmpegAudioExtraction` (file acceptance only). Nothing extracts audio from a video in tests or CI |
| Model catalogue | done | `ModelCatalogTest.catalogIncludesRequiredWhisperFilesForEveryModel`, `baseEnglishModelIsAvailableForTheDefaultUiChoice`. The CI reference job downloads `tiny.en` with `--download-model` |
| First-run `tiny.en` setup in the desktop window | partial | `ui/MainWindow` installs `tiny.en` on first use. No test covers the first-run flow |
| Resumable SHA-256-verified downloads | partial | Implemented in `model/ModelManagerAgent` (HTTP `Range` resume, SHA-256 check before install). No test covers resuming or a hash mismatch |
| CPU / CoreML / CUDA runtime variants + EP override | done | `WhisperExecutionProviderTest.parsesUserFacingProviderAliases`; `JWhisperCliTest.preservesDeviceIdAndProviderFallbackWithoutExplicitProviderFlag`, `mergesEnvironmentDeviceIdAndFallbackWhenExplicitProviderOmitsThem`. CI builds and tests the CPU (3 OS × JDK 17/25), Apple Silicon CoreML and CUDA runtimes; see the hardware note under Open gaps |
| Obsidian Dark / Pearl Light themes, macOS menu bar, `--diagnostics` | done | `AppBrandingAndUiTest.brandThemesAlignWithLogoPaletteAndPassWcagAaContrastIncludingPlaceholders`, `attachesBrandIconsMenuBarAndNonCollapsingMinimumBoundsToWindows`; `JWhisperCliTest.supportsHelpListModelsAndDiagnosticsWithoutInputFile`. CI runs `--diagnostics` |
| Keyboard navigation | partial | Menu shortcuts, mnemonics and key bindings in `ui/MainWindow` and `ui/ThemedControls`. No automated test |
| Brand icon in window, taskbar/dock, app image and DMG | done | `AppBrandingAndUiTest.bundlesCompleteMultiResolutionBrandIconSetInClasspath`, `attachesBrandIconsMenuBarAndNonCollapsingMinimumBoundsToWindows`; `ui/AppIcons`; `packageAppImage` in `build.gradle` passes `--icon` to jpackage |
| Self-contained app images and macOS DMG | done | `packageAppImage` and `packageDmg` in `build.gradle`. The v1.0 release publishes macOS CPU and Apple CoreML DMGs and zips |
| Release workflow with per-platform archives + `SHA256SUMS` | done | `.github/workflows/release.yml` and `scripts/checksums.py`. The v1.0 release has 7 archives and `SHA256SUMS` |
| CI on Windows/Linux/macOS, JDK 17/25, CPU/Apple/CUDA jars, CLI smoke and JFK transcription | done | `.github/workflows/build-jars.yml` |

## Open gaps

Behaviours that are implemented but have no test or artifact. In priority order:

1. **Engine paths.** Beam search, temperature fallback (automatic; the schedule
   is fixed and not user-configurable), seeking past the first 30 s window and
   `--prompt` are never executed by a test. A test needs either a recorded
   session fixture or a CI fixture longer than 30 s.
2. **Language detection and translation.** No test calls `detectLanguage` or
   performs a translation; both need a multilingual model.
3. **Model storage and downloads.** No unit test for `model/ModelStore` or
   `model/ModelManagerAgent`, for resuming an interrupted download, or for
   rejecting a SHA-256 mismatch.
4. **Desktop flows.** No automated test for the English-only guard, live format
   switching, first-run `tiny.en` setup or keyboard navigation in
   `ui/MainWindow`.
5. **Batch transcription.** No test or CI job transcribes more than one
   input; the CLI batch loop and the desktop folder path are untested.
6. **Video input.** No test or CI job extracts audio from a video file.
7. **Accelerator runtimes.** CI builds and unit-tests the Apple Silicon CoreML
   and CUDA variants but has no matching hardware, so it never transcribes on
   them.

## Local verification

Verified 2026-12-02 on Windows 11 with JDK 17.0.21 and the Gradle 9.8.2
wrapper, and re-verified 2026-12-04 on macOS (arm64) with JDK 21.0.2:

```sh
./gradlew test                           # BUILD SUCCESSFUL: 36 tests, 0 skipped, 0 failed
./gradlew "-PjwhisperRuntime=cpu" test   # BUILD SUCCESSFUL: 36 tests, 0 skipped, 0 failed
./gradlew "-PjwhisperRuntime=cpu" fatJar # CPU fat jar (run by CI)
```

## Deliberately out of the v1.0 ledger

These are listed in [features.md](features.md) as **Not in v1.0** and are not
completion criteria for this release: code signing/notarization, a Windows
installer, bundling `ffmpeg`, live dictation, and accelerated-performance
guarantees.
