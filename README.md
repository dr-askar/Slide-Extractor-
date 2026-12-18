# SlideExtract Study 0.6.0-p6

[Lecture-wide rewriting and accounts](docs/ACCOUNTS.md)

من النماذج اختر الإنترنت والحسابات. عند بدء مشروع اختر استخراج وصياغة، أو من مشروع قائم اختر صياغة المحاضرة.
[Optional study assistant and privacy](docs/ASSISTANT.md) · [Background tests](docs/BACKGROUND.md)

للمساعدة عبر الإنترنت اختر نسخة Assisted، ثم افتح شريحة واختر مساعد الدراسة. راجع النص قبل كل إرسال. تبقى نسخة Offline دون صلاحية إنترنت.
[Phase 0 diagnostics and baseline](docs/PHASE0.md) · [Engineering plan](docs/PLAN.md)

نسخة تجريبية بتفريغ مستقل عن توقيت الشرائح. اختر لغة الشرح، ثم صدّر PDF + Notes مباشرة إذا لم تحتج الصياغة. خيار الويبينار للكاميرا المنفصلة فقط. راجع [تفاصيل الاختبار](docs/CONTINUOUS.md).
[Version history and checks](CHANGELOG.md)

لإعادة معالجة الصوت فقط افتح المشروع واختر **تفريغ جديد** وحدد لغة المحاضر. احتفظ بنسخة من التفريغ القديم قبل استبداله. لا تتغير الصور أو نصوص OCR. إذا تغير النص، قد تحتاج لإعادة صياغة المسودات المرتبطة به. قارن نفس الدقيقة من التسجيل مع Whisper Base وWhisper Small إذا كان مثبتاً.

ثبّت التحديث فوق الإصدار السابق. يظهر رقم الإصدار في الشاشة الرئيسية. للفيديو المحلي يمكنك تفعيل **مسح سريع** من إعدادات الاستخراج، ثم السماح بالإشعارات والانتقال إلى تطبيق آخر. لأفضل دقة مع النصوص الصغيرة والشرائح القصيرة اترك المسح السريع معطلاً. تبقى مشاركة الشاشة بحاجة إلى عرض المحاضرة والشاشة مفتوحة. قد تتوقف المعالجة بسبب الحرارة أو انخفاض البطارية أو قيود النظام. استخدم متابعة من المشروع عند الحاجة.

بعد التفريغ اضغط **صياغة المحاضرة**. راقب عدد المسودات المتاحة فوق زر التصدير. اختر **PDF + مسودات الذكاء الاصطناعي** لتصدير المسودات الموسومة دون اعتماد فردي. يحتفظ **PDF + Notes** بالصياغات المعتمدة فقط، ويُظهر مصدر المقتطفات عند غياب صياغة معتمدة. عند ظهور «راجع التسجيل» قارن كلام المحاضر بالشريحة. لا تعتمد على مسودة غير مراجعة للمعلومات الطبية.

The draft PDF is opt-in. Stale drafts or drafts with unsupported numbers fall back to transcript excerpts. Short Arabic fragments paired with Latin capitals are kept beside the source text for verification. Other errors remain possible. Arabic search depends on reader support for visual glyph order and ActualText. The alignment and duplicate checks use bounded image buffers and retain hidden slide records.


ثبّت التحديث فوق النسخة السابقة دون حذفها. أعد استيراد الفيديو كمشروع جديد مع تفعيل الاقتصاص التلقائي للحصول على التحسينات. يمكنك إعادة تصدير مشروع قديم للاستفادة من تخطيط PDF الجديد فقط.

With automatic framing enabled, moving corner tiles with matching frame edges and stable interior detail can be excluded from comparison and OCR. The original picture remains intact. Review hidden slides when important changes occur within a corner. Adjacent duplicate frames now share a speech interval on first transcription. Revisited slides keep their timestamps. Study PDF includes a text layer for visible notes and places short notes below a larger slide. Long notes still have a space limit. Use Markdown for full text.


Early Android prototype for turning local lecture videos into study material. Kotlin, Compose Material 3, Room FTS4, MediaCodec, Tesseract and PDFBox. English and Arabic interface. Android 10+, 64-bit ARM or x86.

## الصياغة على الجهاز

يمكن تثبيت تحديث 0.5.3 فوق نسخة 0.5.2 الموقعة بالمفتاح نفسه. أبقِ النسخة القديمة مثبتة أثناء التحديث للحفاظ على المشاريع. افتح **النماذج** ثم **نموذج الصياغة المحلي**. إذا كان لديك ملف GGUF، اضغط **اختيار ملف GGUF** واختره من التنزيلات بعد اكتمال التنزيل. يحدّد التطبيق الإصدار بالبصمة والحجم الدقيق. لا يلزم تنزيل الملف مرة أخرى عند تبديل النماذج المثبّتة.

للاستخدام الخفيف اختر Qwen3 1.7B. لتجربة النموذج الأحدث اختر Qwen3.5 2B الذي يحتاج ذاكرة أكبر. عند نقص البيانات تأكّد من انتهاء التنزيل أو جرّب مدير ملفات آخر. عند اختلاف البصمة مع تطابق الحجم نزّل الملف المحدّد من جديد. لا يتم استبدال نموذج مثبّت بأي ملف فشل التحقق منه.

عند توفر نص الشريحة أو التفريغ وحده، تُصاغ الملاحظة من النص المتاح. قد يُبقي التطبيق المقطع بلغته الأصلية عند الاشتباه بإضافة أرقام أو تغيير النفي أو جهة العين أو ذكر مصدر غير متاح. راجع الصياغة قبل اعتمادها، خصوصاً الأرقام والنفي وجهة العين.

فعّل قراءة النص وتفريغ الصوت، ثم افتح شريحة واضغط **صياغة ذكية** أو اختر **صياغة المحاضرة**. حدّد لغة النتيجة. تظهر الصياغة كمسودة. اختر **مراجعة وتعديل** وقارنها بالمصدرين قبل الاعتماد. الصياغة المعتمدة تظهر في البحث وتصدير PDF + Notes وMarkdown. حفظ المسودة يزيل الاعتماد. إذا عدّلت النص الأصلي أعد الصياغة.

## Local writing in 0.5.1

The prototype uses application ID `pro.slide.extract.notebook` and runs alongside 0.4. Keep 0.4 for its existing projects. Export what you need before uninstalling any build. Model files live in each app's private storage.

Install a matching signed APK over 0.5 without uninstalling it. Use **Models → Local writing model → Select local GGUF** to reuse a completed download. If you already imported the original model, the update detects that private copy automatically. Both models can coexist. Only one loads for a writing job. Choose the installed alternative and tap **Use this model** to switch.

| Verified Q4_K_M file | Exact size in bytes | SHA-256 |
| --- | ---: | --- |
| [Qwen3 1.7B](https://huggingface.co/unsloth/Qwen3-1.7B-GGUF/resolve/d7f544eead698dbd1f15126ef60b45a1e1933222/Qwen3-1.7B-Q4_K_M.gguf?download=true) | 1,107,409,472 | `b139949c5bd74937ad8ed8c8cf3d9ffb1e99c866c823204dc42c0d91fa181897` |
| [Qwen3.5 2B](https://huggingface.co/unsloth/Qwen3.5-2B-GGUF/resolve/f6d5376be1edb4d416d56da11e5397a961aca8ae/Qwen3.5-2B-Q4_K_M.gguf?download=true) | 1,280,835,840 | `aaf42c8b7c3cab2bf3d69c355048d4a0ee9973d48f16c731c0520ee914699223` |

Files can be transferred offline or downloaded in an external browser. The default offline APK has no Internet permission. Each import reserves space for the private copy and allows a safety margin. Keep 1.25 GB or 1.40 GB free respectively after downloading. The rounded browser size does not establish completeness. The importer detects both packs from their actual bytes and digest, independent of the file name. A truncated stream that was reported complete is re-opened once via a file descriptor. If that still fails, compare the read and expected byte counts in the dialog or use the other picker. A different checksum at exactly the expected size requires a fresh verified copy. No failed import replaces a working model.

Finish OCR and speech first. **Draft a note** handles one slide, **Draft lecture notes** skips existing current drafts and hidden slides. The input combines OCR and timestamp-aligned speech, including additional occurrences of a repeated slide. When only one source is available, the model receives a single passage. A check for phrases that imply a missing source or introduce a patient can restore that passage verbatim, even when a different output language was requested. Pick Arabic, German, English or automatic. CPU generation uses llama.cpp v1.1.1 with memory mapping and a 2048-token window. Long sources are split into sections. Start with one slide on a phone. An initial available RAM check, battery and heat checks may pause work. Restart the batch to pick up completed slides. The real cost in time and memory depends on hardware.

Generated drafts can misstate numbers, terminology, laterality and negation. Lines with recognized paired eye labels and values are kept verbatim. If a draft introduces a numeric value or changes a recognized negation or left/right cue, the writer retries once and then keeps the original passage if the check still fails. Heuristics flag some omissions and mismatches. Edit unrecognized new numerals before approval. These checks cannot verify factual accuracy. Compare both sources and approve each slide individually. Only current, approved text enters search, Markdown and the PDF + Notes panel. A changed input invalidates approval. Markdown includes full text, while long notes can run past the fixed PDF panel. TXT is the original transcript.

The OCR reader compares spatially overlapping lines from distinct Tesseract passes, retaining the original box and protecting recognized signs, values and common units. A high-pass filter and adaptive trimming reduce low-frequency drift and long stretches of silence before Whisper. These are heuristics. Measure accuracy on representative recordings before relying on them.

## محاضرات الشاشة

افتح المحاضرة في زوم أو أي تطبيق ثم اختر **زوم أو أي تطبيق**. اختر نافذة المحاضرة من شاشة المشاركة في أندرويد إن أمكن. عند مشاركة الشاشة كاملة قد تظهر الرسائل الخاصة. ابدأ بإذن، وأوقف المشاركة من إشعار التطبيق أو مؤشر النظام. يبدأ الالتقاط بعد ٣٫٥ ثوانٍ ويتطلب محتوى غير محمي. يحفظ التطبيق الشرائح المستقرة وتوقيتها، ولا يحفظ فيديو كاملاً.

الشرائح وحدها هي الخيار الافتراضي. عند اختيار صوت الوسائط حدّد تطبيق الصوت نفسه. صوت المكالمات محجوب عادةً في زوم. لا يستخدم التطبيق الميكروفون. إذا ظهرت الترجمة فعّل خيار الشرائح والترجمة واجعل الترجمة في الربع السفلي من الشاشة. اختر بعد الإيقاف «قراءة الترجمة» ثم اسحب المؤشر لاختيار عيّنة وحدّد سطورها. هذا تعرّف ضوئي على السطور الظاهرة وقد يخطئ أو يفوّت بعض الكلام. إذا توفر لديك تسجيل صوتي أو ملف موقّت بعد اللقاء يمكنك ربطه بالشرائح وضبط وقت البداية.

## Screen lectures

Screen mode does not require a YouTube URL. Use a single application window if offered by Android, or switch to the lecture immediately after approving full-display sharing. Use only material you are allowed to capture. Each session uses a fresh MediaProjection grant. Rotation and app resizing use the existing virtual display. Stable frames are sampled for up to four hours, without recording a continuous video. Protected content may be blank. On older Android versions a full display capture can include other apps and notifications.

Audio is off by default. Optional playback capture is filtered to the UID of the selected launcher app and Android's eligible media usages. The system chooses the video window independently. Select the same app for both. Device policy, the source app and Android communication audio restrictions can result in silence. If so, continue with the extracted slides. No microphone, accessibility service or call audio source is used.

For meetings with permission to capture visible subtitles, enable captions in the meeting and place them in the bottom quarter. The optional caption mode ignores that band during slide comparisons. It samples changed strips at most once per 1.5 seconds, up to 300 MB with a 150 MB space reserve. After the session, select a representative sample, crop around the words and read them. Captions are approximate and rapid changes can be missed. Private temporary strips are removed after successful OCR, manual strip deletion or project deletion. This mode does not request audio permission. It does not activate or provide a captioning service for the source app.

To align a separate local M4A, MP4, VTT or SRT with a screen session, enter the position of the first shared frame on the external recording's clock. For example, enter 12:30 if the first shared frame is 12 minutes and 30 seconds into the recording. Keep the original media available. The app clips to the captured interval. The clocks can drift after pauses.

## Study features

Choose one to three OCR languages (Arabic, English, German, French, Spanish, Turkish). Arabic, English and German use tessdata_best. OCR can retry with a histogram-adjusted, enlarged and sharpened copy. Weak lines are read in isolation. An independent scan for horizontal ink bands also retries lines that page segmentation missed, including Arabic text on dark slides. Use Read again to compare a full re-read before accepting a replacement. The automatic screenshot crop is a rectangular panel heuristic and can miss or clip content. Originals remain available in the crop editor.

For a local lecture, turn on transcription before extraction. Audio runs in a separate phase after OCR to limit peak memory. Whisper Base multilingual INT8 uses CPU inference via sherpa-onnx. Audio is downmixed, low-pass filtered when downsampling and resampled to 16 kHz. Within each slide the app looks for a quiet interval after 14 seconds, with a 25-second cap and 1.1-second overlap for continuous speech. Slide boundaries and sentence breaks are approximate. Summaries use extractive TextRank with OCR term overlap. Verify numbers and clinical detail in the recording. The default summary does not require the optional writing model. PDF + Notes uses a raster summary panel with a searchable slide. Markdown includes full transcript and key sentences. The new app uses a distinct package ID so it can coexist with the old test build.

## Zoom and speech accuracy

Import an authorized local MP4 or M4A via Zoom / Audio. Audio-only files have 90-second chapters. To use existing captions, turn speech off during extraction and attach a UTF-8 VTT or SRT with the same time origin afterwards. Cue start times determine placement. An import replaces transcripts and summaries. A new transcript can also be requested for a previously processed local recording. TXT preserves chronological timestamps. Live mode captures permitted visible slides and optional visible captions. It does not capture call audio.

Whisper Base is included. To try the larger multilingual Small model run `bash small-pack.sh` on a build machine, transfer `build/Whisper-Small-Offline.zip` to the phone and select Install Small under Models. No need to unzip it. The app verifies the three model files against pinned SHA-256 digests. Leave at least 430 MB of free space. Switch back to Base for lower memory use. Existing projects are unchanged until you request a new transcript.

## البدء

اختر **فيديو** من الجهاز. إذا كانت الشريحة جزءاً من الشاشة يمكنك تحديد زواياها الأربع قبل الاستخراج. افتح أي شريحة لمراجعتها أو كتابة سؤال أنكي. راجع الشرائح المخفية لاسترجاع أي مرحلة مدموجة. التصدير يضم الشرائح الظاهرة وفق ترتيبها الحالي.

من يوتيوب اختر **مشاركة** ثم SlideExtract Pro، أو الصق الرابط في زر YouTube. يمكنك ربطه بفيديو محفوظ محلياً أو التقاط الشرائح أثناء المشاهدة بإذن مشاركة الشاشة. اختر مشاركة نافذة يوتيوب فقط إن أمكن. عند مشاركة الشاشة كاملة قد تظهر إشعاراتك في الصور. أوقف المشاركة من مؤشر النظام أو الإشعار. لا يوجد تنزيل للفيديو. توقيت الالتقاط المباشر تقديري ويتأثر بالتوقف والإعلانات وتغيير السرعة.

## Local workflow

Choose a local video from a provider supporting persistent access, set the crop and OCR language, then extract. Manual corners override automatic layout tracking. Filmed mode proposes a bright screen from a single preview and waits longer for changes. Use manual adjustment for a dark projector or a moving camera. Final builds hide earlier states only when visual addition and OCR containment agree. Turn off combining to keep every stable step. The motion gate excludes the detected panel margins. A second pass compares the last 20 distinct cropped images with small translation compensation, regional change limits and checks for changed numbers, signs and laterality in OCR. It can miss repetitions or hide small changes. Inspect Hidden to review or restore them. A repeated slide retains its own timestamp and is included in the original slide's transcript. Merge keeps the selected image, moves notes and hides the preceding one.

Export one slide per page, four or six with space for notes, Markdown ZIP with images, or legacy Anki APKG. The note field becomes the flashcard question. Otherwise the first recognized line is used. Inspect OCR numbers, images and text order before relying on them. Protect your exported files separately.

## YouTube links

Paste a watch, youtu.be, shorts, embed or live link, or share plain text from YouTube. The app drops tracking parameters and preserves the start time. Opening the link launches the external player, which normally needs internet. No API credentials, downloads or embedded browser. Pairing assumes the local copy starts at the linked timestamp. Live mode uses Android MediaProjection only with explicit consent and a visible foreground service. Use only material you may capture. Choose the YouTube window, play landscape after the short startup delay, then stop from Android or the notification. Audio is off by default. With explicit audio permission the live mode requests playback only from the YouTube app UID. The microphone is never used. Android or YouTube may block playback capture. Text recognition is deferred until sharing stops so the live player does not have to wait for OCR. Allow the OCR pass to finish, then select Transcribe. The transcript editor updates the matching summary and search index. Temporary 16 kHz mono PCM (~115 MB/hour) stays in private no-backup storage until transcription succeeds or the project is deleted. Use 1× speed for best results. Protected content can appear blank. Full-screen sharing can include private notifications and other windows. Live timestamps are estimates based on elapsed time and the selected playback rate. They drift during ads, seeks and pauses. Live processing ends after four hours or at a safety stop and cannot be resumed. Local processing supports pause and resume.

## Build

Install JDK 17, Android SDK platform 35, build-tools 35.0.0, Gradle 8.11.1, NDK 28.2.13676358, CMake 3.22.1 and DejaVu Sans. Set ANDROID_HOME. On Linux run these commands from the repository root.

```sh
bash prepare.sh
gradle testDebugUnitTest assembleDebug
```

The preparation script fetches six tessdata 4.1.0 models, the sherpa-onnx AAR and the Whisper model bundle during **build**, checks SHA-256 and copies DejaVu Sans. Set SLIDE_FONT to override the local TTF path. Dependencies and models require internet on the build machine once. The APK contains all required models. Whisper Small and both Qwen writing models are optional. Only the optional assisted build includes INTERNET. No analytics, cloud OCR or microphone recording. The Room database, images and OCR files use the app's no-backup directory. Exports and external players are controlled by the user. The debug build is for testing. Use your own private signing key for distribution and updates.

Output is build/outputs/apk/debug/SlideExtract-debug.apk. For a device test install ffmpeg with drawtext and libx264, then run

```sh
bash fixture.sh
gradle connectedDebugAndroidTest
```

The device test uses a synthetic nine-second lecture. It checks decoding, stable states, OCR, index lookup and export containers. It does not certify performance on long videos, Arabic copy order in all PDF readers, deck import, or YouTube screen sharing. Verify those on target devices.

## Limitations

This build samples decoded YUV frames on CPU with MediaMetadataRetriever fallback. Codec support, speed and thermal behavior depend on the device. Changing layouts and PiP use motion and edge heuristics. Aggressive motion can hide real changes, and short slides may be missed. No guaranteed recovery of glare, hidden pixels, moving-camera stabilization or automatic speaker detection. Ink saver and whiteboard contrast are optional PDF-only transformations. They can alter diagnostic images. Use the standard PDF to preserve source colors. Verify before deleting source files. Large exports should stay in the foreground. The APK is an early test build.

## Third-party components

Tesseract4Android, Tesseract language data and PDFBox use Apache 2.0. The DejaVu font license and Apache license are included under src/main/assets. The preparation script verifies the llama.cpp archive and includes its MIT license. Qwen3 1.7B and Qwen3.5 2B are optional separate downloads. See the upstream projects for dependency notices.

Run `bash fixture.sh` before `gradle connectedDebugAndroidTest`. CI additionally builds a test-only Small pack to verify installation, model loading and transcription of simulated player audio. Set `TEST_SMALL=true` to include that large fixture locally. A CI-only emulator test opens the app, exercises the system consent UI, displays synthetic static slides, stops sharing and checks the resulting files. Real third-party apps and protected meetings are not part of this test.

For a smaller ARM64-only package run `gradle -Pphone assembleDebug`. Use the default build for x86_64 emulator tests.

On the CI emulator, a push containing `[test-writer]` in the head commit message also runs `test-writer.sh`. This extra test verifies both GGUF downloads on the build host and transfers them to a fresh Android emulator. It exercises the system Downloads picker for the original model, automatic detection of the newer file, local inference with both, paired measurements and the Arabic UI using synthetic inputs. Only the test screenshots are uploaded as a separate preview artifact. The test removes both imported models. Ordinary builds omit the extra model downloads.
