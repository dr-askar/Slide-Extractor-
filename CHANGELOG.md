# SlideExtract changes

## 0.6.0-p8 · build 18 · 2026-12-18

The assisted test build adds [grouped Smart notes, selective repair and live progress](docs/ACCOUNTS.md). Existing projects can export saved drafts locally with visible source warnings. Long notes continue beside the original slide. Speech and note generation can overlap during extraction. The selected speech model is respected by default. Storage remains at Room schema 7.

## 0.6.0-p2 · build 12 · 2026-12-17

[Continuous speech windows](docs/CONTINUOUS.md), Room 7 checkpoints, script and prompt checks, optional detached camera detection, named model metrics. Diagnostic builds are private tests.

## 0.6.0-p0 · build 11 · 2026-12-17

Diagnostic test release with project-local stage metrics, CSV export and R8. [Reproduction and limitations](docs/PHASE0.md). No change to detection, speech segmentation or stored projects.

## 0.5.5 · build 10 · 2026-12-16

Local transcription keeps one-sided stereo microphones and avoids destructive summation on strongly inverted channels. The input gate accepts quieter audio and allows up to 16× gain. Relative RMS over decoder packets looks for a 120 ms pause near slide changes, with a 900 ms hard deadline. Whisper receives shorter internal near-silent gaps after slide assignment. No model or network dependency was added. Quiet noise can also be amplified. Continuous narration can still cross a slide boundary.

For selected pain negations and English technical heading patterns with Arabic speech, preserve source wording for review during generation and unapproved export. This limited heuristic can skip useful rewriting and cannot validate clinical correctness. Avoid a second RTL reversal in MuPDF by omitting ActualText for fully encoded Arabic lines.

Run the 0.5.4 Gradle checks including SpeechQualityTest. For device comparison save the old transcript first, rerun New transcript with the same model and language, compare to a manually corrected excerpt including quiet speech and transitions, count missed terms and record runtime. Check Arabic PDF search in several readers. No device accuracy or throughput gain is claimed.

## 0.5.4 · build 9 · 2026-12-16

The launcher label, home screen and processing notification now use the Gradle version. The old launcher label still said 0.5.1 after updates. The package ID is unchanged.

Local extraction and transcription use the foreground service and saved progress. The service requests intent redelivery for local jobs and captured OCR if Android restarts it. Reopening a completed video stage skips decoding when transcription is still pending. A timed partial wake lock renews during ongoing work and is released on exit. Exports now run in the service, independent of the Compose screen. Screen consent, export destinations and AI rewrite requests are never automatically replayed. A force-stop, system execution limits, low battery or thermal pressure can still interrupt work. Resume local jobs from the project. Restart interrupted exports manually.

The decoder queues up to six available input buffers before polling for output. Local analysis thumbnails read the luma plane. Colour slides still use all three planes. Optional Fast scan uses a 900 ms stable sampling interval instead of 500 ms, retains 180 ms transition checks, caps the saved long edge at 1920 pixels and allows a confident first OCR pass to finish early. It may miss brief slides and small text. Whisper and Qwen settings are unchanged. The sampling change is not an end-to-end speed measurement.

### Verification

Run `gradle -Pphone testDebugUnitTest assembleDebug compileDebugAndroidTestKotlin`. RuntimePolicyTest covers recovery exclusions, codec scheduling, a synthetic three-slide sequence in both modes and conservative OCR fallback. BackgroundTest exercises local processing after Home in the API 30 CI emulator with the generated lecture fixture. A successful compilation alone does not establish a passing device test.

For device QA, install over the previous signed build, confirm the home version and check notification access. Compare both modes on the same local video and record elapsed time, missed slides, OCR errors and pauses. Switch apps, then lock the phone during local processing. Check progress on return, pause and resume. Export a PDF and leave the app. Check the last page and text layer. Test screen capture separately with the source visible. Do not commit recordings, model weights, user notes or signing keys.

## [0.5.3 · build 8](https://github.com/dr-askar/Slide-Extractor-/commit/564383788956768a0bfa2bea3764824924453520)

Explicit AI draft export, source checks for short bilingual fragments, Arabic PDF search changes, OCR retries and colour checks for duplicate candidates.

## [0.5.2 · build 7](https://github.com/dr-askar/Slide-Extractor-/commit/b3becf1b04eba2d99d448362d59c8393a4ea997a)

Moving webcam detection, signed image alignment fix, speech intervals for adjacent repeats and a searchable study-note layer.

## [0.5.1 · build 6](https://github.com/dr-askar/Slide-Extractor-/commit/ecad627f9dcd52c9739f9950f2ca0fd82a7c0c5b)

Local writing, model verification and checks against changes to numbers, negation and laterality.
