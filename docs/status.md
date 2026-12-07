# JWhisper v1.0 — readiness ledger

This is the live completion ledger for the v1.0 scope described in
[features.md](features.md). A row is **done** only when the capability is
reachable by a user and covered by a test or a release artifact. A row is
**partial** when the code is reachable but at least one listed behaviour has no
test or artifact; those behaviours are collected under
[Open gaps](#open-gaps).

Evidence was audited on 2026-12-07 (60 tests in 14 classes). Tests that need
`ffmpeg` (audio/video decoding, CLI startup checks) skip themselves when it is
not on `PATH`; the CI Linux jobs install it.

| Area | Status | Evidence |
|---|---|---|
| Decoder setup, tokenization and feature extraction | done | `WhisperGenerationConfigTest` (2), `WhisperTokenizerTest`, `WhisperFeatureExtractorTest`. The CI job *Reference transcription / tiny.en / JFK* transcribes the 11 s fixture with the default `--beam-size 1` |
| Beam search (`--beam-size` > 1), temperature fallback, seeking across 30 s windows, `--prompt` | done | `WhisperOnnxEngineTest.beamSearchKeepsTheHighestScoringSequence`, `temperatureFallbackRetriesWhenCompressionRatioIsTooHigh`, `longFormAudioUsesTimestampSeekingAcrossWindows`, `initialPromptIsPrependedToDecoderTokens` drive the real decoding loops with scripted logits. The ONNX inference adapter is exercised by the CI reference transcription job |
| Language detection (`--language auto`, the default) | partial | `WhisperOnnxEngineTest.detectedLanguageIsReportedAndUsedForDecoding` (scripted logits). No multilingual model is available to CI, so real detection inference is unverified |
| Translate to English (`--task translate`, `--translate`) | partial | `WhisperGenerationConfigTest.buildsMultilingualLanguageTaskAndTimestampSequence` (task tokens); `JWhisperCliTest.parsesAllTranscriptionExportAndProviderFlags` and `rejectsUnsupportedTaskValuesDuringParsing` (parsing); `WhisperOnnxEngineTest.translateTaskUsesTheTranslateToken` (decoder prefix with scripted logits). No test performs a real translation |
| English-only model guards | done | CLI: `JWhisperCliTest.rejectsEnglishOnlyModelWithTranslationBeforeDownloading`; desktop: `MainWindowInteractionTest.englishOnlyModelLocksLanguageAndTaskControls`; engine: `WhisperOnnxEngineTest.englishOnlyModelRejectsTranslationAndForeignLanguage` |
| Local-only storage under `~/.jwhisper/models` | partial | `platform/PlatformAgent` resolves the directory; `model/ModelStore` and `model/ModelManagerAgent` manage it. `ModelManagerAgentTest` covers downloading into a configured directory, the `models.json` store, default-model selection and deletion. No test covers the desktop Model Manager dialog |
| TXT / SRT / VTT / JSON export | done | `TranscriptionExporterTest` (4); `JWhisperCliTest.infersOutputFormatFromOutputExtensionAndEnablesTimestampsForSubtitles`, `rejectsNoTimestampsWhenSubtitleFormatRequested`. CI validates the TXT and SRT reference output |
| Live format switching in the desktop window | done | `MainWindowInteractionTest.formatMenuSwitchesEditorAndSaveActionsLive` clicks the View-menu format items and asserts the editor presentation, timestamp lock and Save action labels follow the selection |
| Single-file transcription (desktop + CLI `--output`) | done | `AudioInputAgentTest.droppedFilesUseTheFirstFileAndAddANote`; the CI reference job transcribes one file through the CLI to TXT and SRT |
| Batch/folder transcription (desktop + CLI `--output-dir`) | partial | `AudioInputAgentTest.collectsBatchMediaFromFilesAndNestedFoldersSkippingHiddenAndUnsupported` (input collection); `JWhisperCliTest.rejectsSingleOutputFileOrStdoutSubtitlesWithMultipleBatchInputs` (argument validation), `batchOutputDirectoryTargetAvoidsOverwritingExistingTranscriptsOnDisk` (output naming), `batchLoopWritesOneTranscriptPerInputAndAvoidsNameCollisions`, `batchLoopRendersAllStdoutEntriesInInputOrder`, `batchLoopStopsOnFailureAndKeepsCompletedOutput` (batch loop). The CI reference job transcribes two inputs in one invocation, and a two-input batch was verified locally with tiny.en. The desktop queue still has no automated test |
| Audio input via `ffmpeg` | done | `AudioInputAgentTest.acceptsSupportedAudioExtensionsCaseInsensitively`, `rejectsUnsupportedFilesWithSimpleMessage`; `FfmpegAudioDecoderTest.decodesMono16kFromAWavFile` (skips without `ffmpeg`). The CI reference job decodes a FLAC through `audio/FfmpegAudioDecoder` |
| Video input via `ffmpeg` | done | `AudioInputAgentTest.acceptsSupportedVideoExtensionsForFfmpegAudioExtraction` (file acceptance); `FfmpegAudioDecoderTest.decodesAudioFromAMp4VideoFile` generates an MP4 with ffmpeg and extracts its audio track (skips without `ffmpeg`; CI installs it on Linux) |
| Model catalogue | done | `ModelCatalogTest.catalogIncludesRequiredWhisperFilesForEveryModel`, `baseEnglishModelIsAvailableForTheDefaultUiChoice`. The CI reference job downloads `tiny.en` with `--download-model` |
| First-run `tiny.en` setup in the desktop window | partial | `ui/MainWindow` installs `tiny.en` on first use. No test covers the first-run flow |
| Resumable SHA-256-verified downloads | done | `ModelManagerAgentTest.downloadsVerifiesAndInstallsModel`, `resumesPartialDownloadWithRangeRequest` (server receives `Range: bytes=4-`), `restartsDownloadWhenServerIgnoresRange`, `rejectsCorruptedDownloadAndRemovesPartialFile` |
| CPU / CoreML / CUDA runtime variants + EP override | done | `WhisperExecutionProviderTest.parsesUserFacingProviderAliases`; `JWhisperCliTest.preservesDeviceIdAndProviderFallbackWithoutExplicitProviderFlag`, `mergesEnvironmentDeviceIdAndFallbackWhenExplicitProviderOmitsThem`. CI builds and tests the CPU (3 OS × JDK 17/25), Apple Silicon CoreML and CUDA runtimes; see the hardware note under Open gaps |
| Obsidian Dark / Pearl Light themes, macOS menu bar, `--diagnostics` | done | `AppBrandingAndUiTest.brandThemesAlignWithLogoPaletteAndPassWcagAaContrastIncludingPlaceholders`, `attachesBrandIconsMenuBarAndNonCollapsingMinimumBoundsToWindows`; `JWhisperCliTest.supportsHelpListModelsAndDiagnosticsWithoutInputFile`. CI runs `--diagnostics` |
| Keyboard navigation | done | `MainWindowInteractionTest.keyboardNavigationExposesMnemonicsAcceleratorsAndBindings` asserts menu mnemonics, format/theme accelerators, the Escape cancel binding and the Enter/Space activators on the drop zone and toggle pills |
| Brand icon in window, taskbar/dock, app image and DMG | done | `AppBrandingAndUiTest.bundlesCompleteMultiResolutionBrandIconSetInClasspath`, `attachesBrandIconsMenuBarAndNonCollapsingMinimumBoundsToWindows`; `ui/AppIcons`; `packageAppImage` in `build.gradle` passes `--icon` to jpackage |
| Self-contained app images and macOS DMG | done | `packageAppImage` and `packageDmg` in `build.gradle`. The v1.0 release publishes macOS CPU and Apple CoreML DMGs and zips |
| Release workflow with per-platform archives + `SHA256SUMS` | done | `.github/workflows/release.yml` and `scripts/checksums.py`. The v1.0 release has 7 archives and `SHA256SUMS` |
| CI on Windows/Linux/macOS, JDK 17/25, CPU/Apple/CUDA jars, CLI smoke and JFK transcription | done | `.github/workflows/build-jars.yml` |

## Open gaps

Behaviours that are implemented but have no test or artifact. In priority order:

1. **Language detection and translation.** Scripted-logit tests cover the token
   selection, but no multilingual model is available to CI (the catalog's
   multilingual models are 3.2–6.5 GB), so real multilingual inference has
   never been executed.
2. **Desktop first-run setup.** `ui/MainWindow` starts a live `tiny.en`
   download on first use and has no injectable downloader, so the flow has no
   deterministic test.
3. **Desktop batch queue and Model Manager.** The CLI batch loop is covered,
   but the Swing queue, per-file views, combined views and the Model Manager
   dialog have no automated end-to-end test.
4. **Accelerator runtimes.** CUDA is blocked: there is no NVIDIA GPU on this
   machine or in CI. CoreML is available on this Apple Silicon host and a real
   transcription ran on it on 2026-12-07, but CI's Linux runners are CPU-only,
   so accelerated inference has no automated test.

## Local verification

Verified 2026-12-07 on macOS (arm64) with JDK 25 (Zulu 25.28+85) and the
Gradle 9.8.2 wrapper:

```sh
./gradlew clean test                          # BUILD SUCCESSFUL: 60 tests, 0 skipped, 0 failed
./gradlew "-PjwhisperRuntime=cpu" clean test  # BUILD SUCCESSFUL: 60 tests, 0 skipped, 0 failed
./gradlew "-PjwhisperRuntime=cpu" fatJar      # BUILD SUCCESSFUL: build/libs/jwhisper-1.0.0-cpu-all.jar
```

The ONNX path was smoke-tested end to end with `tiny.en`: the CLI transcribed
synthesized speech ("Hello, this is a test of the Whisper transcription
engine.") through CoreML, and a two-input batch invocation wrote both
transcripts.

## Deliberately out of the v1.0 ledger

These are listed in [features.md](features.md) as **Not in v1.0** and are not
completion criteria for this release: code signing/notarization, a Windows
installer, bundling `ffmpeg`, live dictation, and accelerated-performance
guarantees.
