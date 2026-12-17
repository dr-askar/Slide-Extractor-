# Phase 0 · 0.6.0-p0 (11)

The instrumentation build keeps the 0.5.5 detection, OCR, transcription and Room schema. Install over a build signed with the same test key. Keep your data if the installer reports a key conflict. This build is for private testing only.

### Baseline on f1bb1a9

Run `SLIDE_RED=1 gradle -Pphone testDebugUnitTest --tests '*PhaseZeroTest' --rerun-tasks`. The two known failures are opt-in so the default suite can still detect unrelated regressions. Remove the opt-in when implementing the corresponding phases.

    sideWebcam: expected [1, 1, 1] but was [200, 200, 200]
    identicalPixelsWithNoisyOcr: A spurious dash must not create a new slide
    2 tests completed, 2 failed

The synthetic 10-minute sequence samples Layout and Gate at 2 Hz with an alternating position every three seconds. The motionless control emits one group. This isolates those functions, excluding panel detection, OCR and export.

ReplayTest accepts a local SLIDE_REPLAY directory containing concatenated 320×180 one-byte grayscale slide images in sample.bin and one OCR string per line in ocr.txt. Never commit the inputs. On a private 452-page export, compare() marked 358 of 451 adjacent pairs as changed across the full frame and 83 within a manually set left 232 columns. For the other 368 pairs, repeated() rejected 259 when given identical pixels and the two OCR strings. This isolates text sensitivity. It cannot establish which differences were genuine or how many pages a new pipeline will emit.

### Performance CSV

Open the project after processing, choose Performance and Save CSV. Files remain in the project until exported or deleted with it. Each synchronous service stage appends one row after it exits. Interrupted processes can lose the current row. A returned stage may have checkpointed early. Decode and inline OCR share the video row. ocrMs is the nested wall time in Tesseract text calls, excluding image preparation. Do not add it again. Frames count analysis callbacks. Model calls count Whisper decodes or writer generation attempts. CPU is process-wide. PSS and thermal maxima are samples at approximately three-second intervals and stage exit. Battery delta is start minus end in percentage points, blank when unavailable. The report includes build, phone model and start time but no media, transcript, file paths or project names.

Compare the same excerpt on the same phone, mode, language and models. Keep exports separate. Record charging and thermal state. Use the private signing environment with `gradle -Pphone -PexistingTestKey assembleRelease` only if its Android debug certificate matches the previous test installation. No keys are committed. The default release build is unsigned.
