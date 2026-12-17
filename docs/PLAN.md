# SlideExtract 0.6.0: engineering review and implementation plan

Reviewed: `dr-askar/Slide-Extractor-` at `f1bb1a9` (0.5.5, build 10), 17 Dec 2026. Nothing in the repository was changed.

Evidence tags: **[CODE]** read in the source. **[SIM]** reproduced by running the app's own Kotlin detection functions on synthetic frames. **[HYP]** hypothesis, must be measured on a device. **[EXT]** external source.

Not done: no APK build, no Android device run, no run of the existing test suite, no access to the lecture video.

---

## 0. Instructions to the coding agent (read first)

1. Do **one phase at a time** (section 9). Stop after each phase and report: files changed, tests run with their output, what was not verified.
2. Start every bug fix with a failing test that reproduces it.
3. Never claim a speed or accuracy gain without a before/after measurement.
4. Do not add more per-case heuristics or regexes to `Dedup.kt`, `Inset.kt`, `LocalWriter.kt`. Replace the mechanism.
5. Do not break user data: no destructive Room migration, keep `applicationId` and the signing key.
6. No `INTERNET` permission (the manifest removes it; keep it that way). Model packs are imported through the file picker.

---

## 1. Root causes, ranked

| # | Cause | Effect | Confidence |
|---|---|---|---|
| R1 | A webcam that does not touch a corner is never excluded | Hundreds of duplicate pages | Very high [CODE][SIM] |
| R2 | Speech is cut at detected slide boundaries | Short context, broken words, extra inference | Very high [CODE] |
| R3 | Language `auto` detects the language per chunk | Arabic/Cyrillic text inside German | High [CODE], link to the symptom [HYP] |
| R4 | Heavy OCR runs synchronously inside the decode loop, once per detected slide | Very slow processing | High [CODE], share of time [HYP] |
| R5 | Duplicate check demands identical "critical terms" from noisy OCR | Duplicates survive cleanup | High [CODE][SIM] |
| R6 | Distributed build may be a debuggable APK; llama.cpp built for plain `armv8-a` | Slow Kotlin loops and slow LLM | CI and CMake [CODE], impact [HYP] |
| R7 | Free-text rewriting by a ~2B model, checked by regex | Meaning changes can pass | Very high [CODE] |

### R1: webcam exclusion fails for this layout

- `Layout.read` masks only corner cells: `(x<2||x>=6)&&(y<2||y>=6)` on an 8x8 grid. A vertically centred webcam is in the middle rows.
- Side-panel detection needs motion in at least 5 of 8 rows and `border()` needs a vertical edge over more than 66% of the frame height. A webcam surrounded by white has neither.
- `speakerTile` only searches corner tiles 40 to 78 px wide on a 320 px frame (12 to 24%). The webcam here is 25 to 35%.
- `panel()` found no slide rectangle in the simulation and returned the full frame.

**[SIM]** One static slide, 10 minutes, webcam at 25/30/35% width, head moving in bursts of 1 to 4 s:

| Condition | "Slides" emitted |
|---|---|
| Webcam 25 / 30 / 35% | 101 / 99 / 101 |
| Webcam motionless | 1 |
| 30%, right column excluded | **1** |

About one page per 6 s, the same as the observed median interval. The synthetic frame is simpler than a real webinar, so confirm on the real video.

**Workaround available today:** import again and use "Adjust four corners" around the slide **before** extraction. A manual crop bypasses the automatic logic.

### R2 and R3: speech is tied to vision

`speech()` calls `complete()` at each slide boundary, which calls `chunks.finish()`. The `PauseChunks` 25 s window is therefore almost never reached when there is a new "slide" every 6 s. Each fragment is decoded alone, with no previous context, and with `language=""` when the voice setting is `auto`. **Yes, this architecture is fundamentally flawed.** 452 boundaries mean at least 452 recognizer calls, each with fixed overhead (sherpa-onnx pads Whisper input, default `tailPaddings=1000` frames).

### R4: OCR cost

For each emitted slide `Reader.scan` can run up to three full-page Tesseract passes, plus up to 4 line retries and 4 band recoveries, on an image scaled to about 2400 px, inside the decoder's consumer callback. Also check the OCR language: the default is `eng+ara`, so a German lecture needs `deu` selected.

### R5: duplicate check

`repeated()` returns false immediately if `protectedTerms(a) != protectedTerms(b)`. That list includes every digit group and every `- / % = +`. **[SIM]** Identical pixels plus one extra OCR hyphen gives `false`. A small head movement alone was tolerated (`true`), so the text condition is the more fragile part. `RecentSlides` also remembers only 20 slides.

### R7: clinical safety

- `cues()` returns three booleans for the whole passage (any negation, any left, any right). "OD oedema, OS none" swapped to the opposite passes.
- `valuesIn(source).containsAll(valuesIn(draft))` allows values to be dropped or reassigned.
- `painConflict` patches the one observed case. The next inversion will be a different word (mild/severe, increased/decreased, contraindicated/indicated).

---

## 2. The most important architectural mistakes

1. No explicit "slide region" concept. Motion, panel, tile and caption heuristics each guess part of it.
2. Visual events control the audio pipeline.
3. The `Slide` row holds frame, OCR, transcript, summary and AI draft together, so one stage cannot be redone without touching the others.
4. Deciding, extracting and OCR happen in one pass, so a wrong early decision costs full OCR and cannot be revised.
5. A generative model is allowed to restate medical facts.

## 3. Five highest-impact changes (in this order)

1. A slide-region (ROI) stage with a user confirmation screen.
2. An independent audio timeline: VAD, locked language, alignment afterwards.
3. Scan, group, then OCR once per group.
4. Release build, stage profiler, then optimisation.
5. Evidence-linked notes: the model selects and orders source sentences, it does not rewrite them.

---

## 4. Pipeline

```
import
 ├─ A  ROI proposal (sparse sample of the whole video) → user confirms or drags
 ├─ B  visual scan at 2 fps inside ROI → fingerprints → Occurrence intervals   (CPU, cheap)
 ├─ C  group occurrences → pick sharpest, latest frame per group → one HQ extraction
 ├─ D  OCR per group representative
 ├─ E  audio: decode → VAD → segments → ASR → TranscriptSegment   (never reads B–D)
 ├─ F  align segments to occurrences by timestamp
 ├─ G  optional: correction suggestions, then study notes
 └─ H  export
```

Order: B, then C/D, then E. E may run in parallel with D only on 12 GB devices after measurement.

### 4.1 Region of interest

1. Seek to about 120 sync frames spread over the video.
2. Find wide near-white (or near-black) gutters and split the frame into blocks.
3. For each block count how often it changes between consecutive samples. A webcam changes often and by small amounts. A slide region changes rarely and by large amounts.
4. Propose the largest "rare change" block with slide-like aspect (1.2 to 1.9). Show it on three frames. **The user confirms.** Offer "save for this layout".
5. Detect layout switches (block structure changes) and start a new ROI segment.

No neural layout model in 0.6.0. Add one only if the labelled benchmark shows geometry plus confirmation is not enough. Optical flow and image embeddings are not needed: they add cost and do not separate "one digit changed".

### 4.2 Change classification inside the ROI

Initial values on a 320x180 luma ROI. They are calibration starting points, not validated thresholds.

| Case | Signal | Action |
|---|---|---|
| Cursor / laser | Changed area < 0.3%, one small blob, moves between frames | Ignore |
| Animation | Not stable for 700 ms | Wait |
| Bullet reveal | New edges, removed edges < 10% of added | Same group, keep latest |
| Picture changes under same title | Any 16x12 block with > 25% changed pixels, stable | **New group** |
| Small numeric change | Changed compact region with text-like edges | New group, flag "check" |
| New slide | Changed area > 8% or structural distance > 0.15 | New group |

When unsure, **keep the page**. A duplicate is a nuisance, a lost OCT or visual field is a failure. Grouping hides, never deletes, and the UI can split a group.

```kotlin
data class Fingerprint(val dHash: Long, val thumb: ByteArray /*320x180*/, val edge: BitSet)

fun same(a: Fingerprint, b: Fingerprint): Verdict {
    val blocks = blockDiff(a.thumb, b.thumb, 16, 12, delta = 32)   // fraction per block
    val maxBlock = blocks.max()
    val total = blocks.average()
    return when {
        maxBlock < 0.04 && total < 0.003 -> Verdict.SAME
        maxBlock > 0.25 || total > 0.08  -> Verdict.DIFFERENT
        else                             -> Verdict.UNSURE        // keep, mark for review
    }
}
```

- **Group before OCR: yes,** for `SAME` pairs.
- **Consecutive** grouping may use the rules above. **Global** grouping (a slide shown again later) must require `SAME` plus matching high-confidence numbers, and each occurrence keeps its own time interval.
- Numbers: compare only from OCR lines with confidence ≥ 80. Ignore punctuation-only differences. Pixel evidence decides when OCR is weak.
- Complexity: O(n·P) for consecutive (n samples, P = 57,600 pixels). Global: dHash shortlist, then pixel check on candidates, O(g²) hash comparisons for g < 500 groups is negligible.

### 4.3 Speech

```kotlin
data class SpeechSegment(val startMs: Long, val endMs: Long, val pcm: FloatArray)

// Producer: decode → 16 kHz mono → Silero VAD. Consumer: one recognizer.
val queue = Channel<SpeechSegment>(capacity = 4)          // back-pressure
// merge VAD segments up to ~28 s; cut only at silence >= 300 ms; 1 s overlap on forced cuts
```

- **Lock the language** per lecture: ask the user, preselect from a vote over 3 to 5 speech windows. For Arabic lectures with English terms lock `ar` and measure the term errors.
- **VAD:** Silero through sherpa-onnx (already a dependency). Drops silence, the main source of `[BLANK_AUDIO]`-type output. Also filter bracket tokens.
- **Alignment:** a segment belongs to the occurrence with the largest time overlap. Never split a sentence to fit a slide.
- **Retranscribe** a segment (with the bigger model) if: script does not fit the locked language, an n-gram repeats 3+ times, or characters per second is implausible. sherpa-onnx Whisper does not give a dependable confidence score, so do not design around one.
- **No denoising by default.** Aggressive enhancement can hurt ASR. Test it on the benchmark first. Keep peak/loudness normalisation.
- Beam search: sherpa-onnx's Whisper path is greedy. Do not plan on beam search there.

**Models.** One third-party benchmark on a Galaxy S10, one 30 s clip, sherpa-onnx [EXT 1]. Real-time factor (lower is faster) and a naive scaling to 80 minutes:

| Model | RTF | ≈ 80 min | Role |
|---|---|---|---|
| Whisper Base | 0.13 | 10 min | Fast preset; weak for your medical German |
| Whisper Small | 0.41 | 33 min | Balanced |
| Whisper large-v3-turbo | 0.60 | 48 min | Maximum Accuracy, flagship |
| Qwen3-ASR 0.6B int8 | 0.53 | 42 min | Challenger with vocabulary biasing |

These are not measurements of your app or of a long, thermally throttled run.

- Keep **sherpa-onnx** as the runtime. Do not add a separate ONNX Runtime Mobile layer.
- **Evaluate Qwen3-ASR 0.6B** (Apache-2.0, German, Arabic, English; accepts context text) [EXT 2][EXT 3]. The current sherpa-onnx source has a `hotwords` field for it. The app ships 1.12.20 and source `master` is at 2.0.4, so this is a major upgrade. No native timestamps: use VAD segment times, which is enough for slide alignment. Memory on 4 to 6 GB devices is unknown; do not enable it there without testing.
- **whisper.cpp** offers `initial_prompt`, beam search and token probabilities. Worth a spike only if Qwen3-ASR disappoints. The benchmark above shows it far slower for Tiny, but the builds were not comparable.
- Parakeet v3 and similar European-only models do not cover Arabic.

### 4.4 OCR-assisted correction

| Technique | Available? |
|---|---|
| Whisper initial prompt in sherpa-onnx | No field in the API [CODE of sherpa-onnx] |
| sherpa-onnx generic hotword boosting | Transducer models only, with `modified_beam_search` [EXT 4] |
| Context/hotwords with Qwen3-ASR | Yes, in current versions; verify on the chosen release |
| Post-ASR lexicon matching | Yes, any model |

Safe design:

- Vocabulary = OCR terms from the current and ±2 groups (confidence ≥ 80, length ≥ 6) plus a small bundled or user-editable ophthalmology list (check licences).
- Candidate only if: normalised Damerau distance ≤ 0.3 **or** matching phonetic key (Kölner Phonetik for German), exactly one candidate, and the original word is not a known word.
- Never touch numbers, units, negations, laterality, or swap one drug name for another.
- Store suggestions; never overwrite the transcript:

```kotlin
@Entity data class Correction(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val segmentId: Long, val start: Int, val end: Int,
  val original: String, val suggested: String,
  val reason: String, val status: String  // suggested | accepted | rejected
)
```

"Thimo Lohl → Timolol" is too far for blind auto-replace. Show it as a suggestion.

### 4.5 Study notes

Default output **without any LLM**: slide image, OCR text, aligned transcript with timestamps. That is already good study material.

Optional LLM, hybrid and evidence-linked:

1. Split sources into numbered units `[S1]` (slide) and `[T7]` (speech).
2. The model returns **only structure**: headings and unit IDs. Constrain it with a llama.cpp GBNF grammar.
3. The app renders the original sentences behind those IDs.

Then negation, doses, laterality and numbers cannot be altered in the body text. Omission and bad grouping remain possible, so always show the full transcript. If free paraphrase is offered, label it "AI draft, unverified", put it beside the source, and highlight any number, negation or side that differs. **No reliable contradiction detection exists without a model or a person. Do not claim it.**

Models: keep the installed **Qwen3.5 2B** for the ID-selection task. **Gemma 4 E2B** (Apache-2.0) [EXT 5] is the challenger; compare on your own German and Arabic set before adding it. Do not add Llama, Phi or Ministral without a measured reason. Verify size, licence and llama.cpp support of the exact GGUF file before shipping.

---

## 5. Performance

**Do first**
- Ship a **release** build (R8). Sign it with the **same key** as the installed app, otherwise Android forces an uninstall and projects are lost.
- llama.cpp: stop forcing `GGML_CPU_ARM_ARCH=armv8-a`. Build CPU variants with dotprod/i8mm selected at run time.
- Profiler (below).

**Decoding.** Keep sequential `MediaCodec` for the scan and confirm a hardware decoder is selected. Convert only sampled frames; analysis needs luma only. Sparse seeking is better only for the ROI samples and for re-extracting a few hundred chosen frames. Keyframe-only scanning misses changes between keyframes.

**Images.** Save one image per group (JPEG about 90, long edge about 1920). Replace the per-pixel `buf.get` YUV conversion for HQ frames with a native or bulk-row conversion.

**Concurrency by RAM**

| RAM | Visual scan + OCR | ASR | LLM |
|---|---|---|---|
| 4 GB | sequential, 1 OCR engine | Base/Small, 2 threads | off by default |
| 6 GB | sequential | Small | alone |
| 8 GB | decode in parallel with scan | Small/Turbo | alone |
| 12 GB | OCR 2 workers, ASR may overlap OCR | Turbo/Qwen3-ASR | alone |

Never keep ASR and LLM loaded together. Bounded channels everywhere. Thread count from measurement, not `availableProcessors()`. Thermal: at `MODERATE` reduce threads, at `SEVERE` checkpoint and pause (current behaviour).

**Background.** Keep the foreground service. Apps targeting Android 15+ get a 6-hour per 24 h limit for `mediaProcessing` and `dataSync` services [EXT 6]: checkpoint every stage and handle `onTimeout`. NNAPI is deprecated; treat NPU backends as a later, vendor-specific experiment.

**Profiler.** One row per stage run: `stage, startMs, wallMs, cpuMs, peakPssKb, modelCalls, ocrCalls, frames, thermalMax, batteryDelta, build, device`. Export as CSV from a diagnostics screen.

**Targets for 80 min, 1080p, mid-range phone [ESTIMATE, not measured]**

| Stage | Target |
|---|---|
| ROI + visual scan | 5–12 min |
| HQ extraction + OCR (~100 groups) | 5–10 min |
| ASR, Whisper Small | 30–45 min |
| PDF | < 2 min |

A fast preset (Base) aims at about 25 to 35 min total. Replace these with profiler data after phase 1.

---

## 6. Application architecture

```
app/            Compose UI, navigation
core/data/      Room, DAOs, migrations
core/media/     decode, extract, audio
core/pipeline/  Stage interface, orchestrator, profiler, thermal policy
feature/roi/  feature/vision/  feature/ocr/  feature/speech/
feature/align/  feature/notes/  feature/export/
models/         model-pack import, checksum, capability check
```

Start as packages in one module; split into Gradle modules later.

Room v7, **additive** (keep `Slide`, turn it into the group representative):
- `Occurrence(id, project, groupSlideId, startMs, endMs)`
- `TranscriptSegment(id, project, startMs, endMs, text, editedText?, model, language)`
- `Correction(...)` as above
- `StageRun(project, stage, inputHash, algoVersion, status, checkpointMs, metrics)`

Rules: set `exportSchema=true` and test migrations 1→7. Old projects keep their transcripts untouched. A stage is redone only when `inputHash` or `algoVersion` changes. User edits live in separate columns and are never overwritten by reprocessing.

```kotlin
interface Stage { val id: StageId; fun inputHash(p: Project): String
  suspend fun run(ctx: StageContext, resumeAtMs: Long, checkpoint: suspend (Long) -> Unit) }
```

States: `PENDING → RUNNING → DONE | PAUSED(reason) | FAILED(error)`, per stage, not one string on `Project`.

**Keep / replace / remove**

| Keep | Replace | Remove (after the benchmark passes) |
|---|---|---|
| Foreground service, wake lock renewal | `Layout`, `speakerTile`, `TileHistory` → ROI stage | `colorMatch` / `sharedTitle` special cases |
| Stereo mix, resampler | Slide-bound `speech()` → independent timeline | `painConflict`, `protectSources` patches (after evidence-linked notes) |
| `Gate` debounce idea, `compare()` metrics | `repeated()` → pixel-first grouping | OCR inside decode callback |
| Room, export, RTL work, model checksum import | Free rewrite → ID selection | Bundled `ara/deu/eng best` and Base model, if moved to packs |

**APK size.** 282 MB is mostly the bundled speech model, Tesseract data and native libraries (measure with APK Analyzer). Ship arm64 only, move ASR models to importable packs. Trade-off: an extra import step, because the app has no network. sherpa-onnx 1.12.20 arm64 libraries are 16 KB aligned (checked). Check the Tesseract and llama libraries too.

---

## 7. User experience

- Flow: import → confirm slide region and lecture language → Fast / Balanced / Maximum → progress per stage with remaining time.
- Review screen: groups with "show the 12 merged frames", split/keep buttons.
- Synchronized transcript: tap a sentence to play it, edit, accept or reject term suggestions.
- "Check" badges instead of invented confidence percentages.
- Tablet/foldable: two panes (slides | transcript).
- Thread counts and thresholds stay hidden.

---

## 8. Testing

**Data:** 8 to 10 short labelled clips (German webinar with side webcam, Arabic+English, incremental bullets, OCT change under one title, visual fields, numeric table update, Zoom PiP, dark theme). Label slide intervals and region; correct 10 minutes of transcript per language; list critical terms. Do not commit patient data or recordings you may not share.

| Metric | Gate for 0.6.0 (initial) |
|---|---|
| Missed distinct slides / images | 0 on the critical set |
| Slide recall / precision | ≥ 0.98 / ≥ 0.85 |
| Pages for the glaucoma webinar | ≤ 120 (estimate was ~85 distinct) |
| Numbers and negations in notes | 100% identical to source |
| WER, medical term error rate | better than 0.5.5 baseline |
| OCR CER | no worse than baseline |
| Alignment error | median < 1 s |
| Time, peak PSS, battery, thermal | recorded for every run |

**Regression tests from the observed failures**
1. Static slide + moving side webcam (25/30/35%) → exactly 1 group.
2. Same pixels, noisy OCR punctuation → merged.
3. One changed digit, one changed image → not merged.
4. Slide changes every 5 s → ASR segments identical to a run with no slides.
5. Language `de` → no Arabic or Cyrillic output kept unflagged.
6. "بدون ألم", "OD 24 / OS 14 mmHg" → unchanged in notes.
7. Upgrade from a v6 database → all projects and edits present.

---

## 9. Roadmap (prompts for the agent)

| Phase | Task | Done when |
|---|---|---|
| 0 | Failing tests 1 and 2; stage profiler; release build with existing signing key | Tests reproduce the bug; CSV from a real run |
| 1 | ROI stage + confirmation screen; feed ROI to `Gate` and `hideRepeats` | Test 1 passes; glaucoma video ≤ 150 pages |
| 2 | Independent audio timeline, VAD, language lock, Room v7 | Tests 4, 5, 7 pass |
| 3 | Scan → group → OCR once; split/merge UI | Tests 2, 3 pass; OCR calls ≈ number of groups |
| 4 | Evaluate Small, turbo, Qwen3-ASR on labelled audio; correction suggestions | Written comparison with WER, term errors, RTF, memory |
| 5 | Evidence-linked notes | Test 6 passes |
| 6 | Model packs, APK size, tablet layout, export polish | Size and upgrade test recorded |

Rough effort is not estimated here: it depends on review and device-testing time.

**First message to give Codex:**

> Read `docs/PLAN.md`. Implement **Phase 0 only**. Write the two failing tests first and show me their output before changing any production code. Do not touch other phases. List anything you could not verify.

---

## 10. Overlooked alternatives

- Ask the user for the original slide PDF/PPTX. Matching frames to real pages gives near-perfect text and timing. Very high value for university lectures.
- Manual "this is the slide area" drag is simpler and more reliable than any detector.
- For screen capture and YouTube, existing captions (where permitted) can replace or cross-check ASR.
- "Draft now, improve overnight": fast pass with Base, optional re-run with a larger model while charging.

## 11. Assumptions in the brief that I would change

- "Better dedup" is not the main fix. Excluding the webcam is.
- "A better ASR model" will not fix 6-second fragments. Fix segmentation first, then compare models.
- "Local AI notes" is not needed for good study material and is the riskiest part.
- "Comparable to excellent human notes" is not a realistic promise on a 4 GB phone.

## 12. References

1. Offline STT benchmark on Android (third party): https://voiceping.net/en/blog/research-offline-speech-transcription-benchmark/
2. Qwen3-ASR 0.6B model card: https://huggingface.co/Qwen/Qwen3-ASR-0.6B-hf
3. sherpa-onnx Qwen3-ASR: https://k2-fsa.github.io/sherpa/onnx/qwen3-asr/index.html
4. sherpa-onnx hotwords: https://k2-fsa.github.io/sherpa/onnx/hotwords/index.html
5. Gemma 4 overview (secondary source): https://en.wikipedia.org/wiki/Gemma_(language_model)
6. Foreground service timeouts: https://developer.android.com/develop/background-work/services/fgs/timeout

Background, not re-checked in this review: Whisper (arXiv:2212.04356), Silero VAD (https://github.com/snakers4/silero-vad), SSIM (Wang et al., 2004), TextRank (Mihalcea & Tarau, 2004), 16 KB pages (https://developer.android.com/guide/practices/page-sizes).
