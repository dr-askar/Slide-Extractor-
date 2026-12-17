# Continuous transcription test build · 0.6.0-p2 (12)

This experimental branch starts from p0 and prioritises audio. It implements parts of phases 1 and 2. There is no model download, new runtime or change to the network policy.

### Audio and timing

The local decoder feeds a bounded buffer of 16 kHz PCM. The window clock follows decoded presentation timestamps and playback speed for live PCM. A timestamp discontinuity over 400 ms starts a new window. Energy and pause detection use the existing 25 s maximum and 1.1 s forced overlap. This is not a neural VAD. Automatic mode tries to lock the language after three matching reported codes within the first five windows. A missing language result leaves detection automatic. Manual selection is preferable for medical lectures.

Room 7 adds SpeechSlice with a composite project and sequence key. Old transcripts are retained during migration. The existing recording is decoded again on resume, reusing matching completed inference windows. Explicit New transcript resets those checkpoints and replaces transcripts after completion. Export reviewed work before reprocessing. Editing a source can invalidate its previous approval. Importing captions or removing the project clears speech checkpoints. Keep the input file and model unchanged during a paused job.

The raw window text remains local. Alignment estimates sentence durations by character count, removes known overlap and chooses the greatest interval intersection. It is approximate, especially with silence, abbreviations, long unpunctuated passages and very rapid transitions. Transfers to slides are committed together after audio finishes. Check warning timestamps against the recording. A flagged passage may be retained verbatim. Suspect scripts, repeated phrases and a limited set of prompt echoes are screened. This does not validate facts.

### Fast workflow

Use Whisper Base for a speed baseline or installed Small for comparison. Choose the spoken language. Export PDF + Notes immediately after audio for extractive excerpts. Batch rewriting is optional. For a lecture with a detached camera enable Webinar under automatic slide detection. Keep this option off for paired medical images. A neutral gutter and motion isolated to one side are required to engage the mask. A manual crop takes precedence. There is no automatic three-frame confirmation or full global grouping yet.

### Evidence and device checks

In the old cut-at-slide test a 60 s continuous synthetic signal with changes every five seconds caused 12 chunks. The new audio-only test produces three windows. This counts windows only. No speed or accuracy ratio follows from it. Profile entries identify the selected model family and requested speech language. Compare identical media, source language, charging and scan settings. Collect CSV, count missed slide changes and compare terms and negations against a human transcript. Do not upload personal recordings or CSV to this repository.

The bundled sherpa-onnx 1.12.20 Android classes do not expose Qwen3-ASR. The current [sherpa-onnx documentation](https://k2-fsa.github.io/sherpa/onnx/qwen3-asr/index.html) lists Android and multilingual support. Benchmark it separately after runtime, ABI and memory checks. Keep Whisper Base and optional Small as controls. Published [Whisper](https://github.com/openai/whisper) speed ratios cannot predict this device. No comparison of clinical error rate or device throughput is available yet.

### Host verification

72 JVM tests completed with zero failures or skips including the opt-in local replay. In the 451 adjacent pairs, whole-frame comparison registered 358 changes. Automatic webinar mode registered 83, equal in count to the manual crop. These are pairwise events in already exported pages, not an end-to-end video measurement or proof of zero missed slides. On the synthetic 25%, 30% and 35% side-camera sequences the gate emitted one group per sequence with the setting enabled. General OCR sensitivity remains, including 259 rejections when substituting identical pixels with different OCR from apparently stable pairs. Only the standalone non-numeric dash case was relaxed.

The SQLite 6→7 creation statement was checked against the generated column and primary key layout. Android tests compiled. An installed upgrade, audio decoding, native language detection and device-level timing were not run on this host.
