# SlideExtract Study 0.4

Early Android prototype for turning local lecture videos into study material. Kotlin, Compose Material 3, Room FTS4, MediaCodec, Tesseract and PDFBox. English and Arabic interface. Android 10+, 64-bit ARM or x86.

## الإصدار 0.4

افتح المحاضرة في زوم أو أي تطبيق ثم اختر **مباشر · زوم أو أي تطبيق**. اختر نافذة المحاضرة من شاشة المشاركة في أندرويد إن أمكن. عند مشاركة الشاشة كاملة قد تظهر الرسائل الخاصة. ابدأ بإذن، وأوقف المشاركة من إشعار التطبيق أو مؤشر النظام. يبدأ الالتقاط بعد ٣٫٥ ثوانٍ ويتطلب محتوى غير محمي. يحفظ التطبيق الشرائح المستقرة وتوقيتها، ولا يحفظ فيديو كاملاً.

الشرائح وحدها هي الخيار الافتراضي. عند اختيار صوت الوسائط حدّد تطبيق الصوت نفسه. صوت المكالمات محجوب عادةً في زوم. لا يستخدم التطبيق الميكروفون. إذا ظهرت الترجمة فعّل خيار الشرائح والترجمة واجعل الترجمة في الربع السفلي من الشاشة. اختر بعد الإيقاف «قراءة الترجمة» ثم اسحب المؤشر لاختيار عيّنة وحدّد سطورها. هذا تعرّف ضوئي على السطور الظاهرة وقد يخطئ أو يفوّت بعض الكلام. إذا توفر لديك تسجيل صوتي أو ملف موقّت بعد اللقاء يمكنك ربطه بالشرائح وضبط وقت البداية.

هذا الإصدار التجريبي مستقل عن 0.3 ولا ينقل المشاريع تلقائياً.

## Screen lectures

Screen mode does not require a YouTube URL. Use a single application window if offered by Android, or switch to the lecture immediately after approving full-display sharing. Use only material you are allowed to capture. Each session uses a fresh MediaProjection grant. Rotation and app resizing use the existing virtual display. Stable frames are sampled for up to four hours, without recording a continuous video. Protected content may be blank. On older Android versions a full display capture can include other apps and notifications.

Audio is off by default. Optional playback capture is filtered to the UID of the selected launcher app and Android's eligible media usages. The system chooses the video window independently. Select the same app for both. Device policy, the source app and Android communication audio restrictions can result in silence. If so, continue with the extracted slides. No microphone, accessibility service or call audio source is used.

For meetings with permission to capture visible subtitles, enable captions in the meeting and place them in the bottom quarter. The optional caption mode ignores that band during slide comparisons. It samples changed strips at most once per 1.5 seconds, up to 300 MB with a 150 MB space reserve. After the session, select a representative sample, crop around the words and read them. Captions are approximate and rapid changes can be missed. Private temporary strips are removed after successful OCR, manual strip deletion or project deletion. This mode does not request audio permission. It does not activate or provide a captioning service for the source app.

To align a separate local M4A, MP4, VTT or SRT with a screen session, enter the position of the first shared frame on the external recording's clock. For example, enter 12:30 if the first shared frame is 12 minutes and 30 seconds into the recording. Keep the original media available. The app clips to the captured interval. The clocks can drift after pauses.

## Study features

Choose one to three OCR languages (Arabic, English, German, French, Spanish, Turkish). Arabic, English and German use tessdata_best. OCR can retry with a histogram-adjusted, enlarged and sharpened copy. Weak lines are read in isolation. An independent scan for horizontal ink bands also retries lines that page segmentation missed, including Arabic text on dark slides. Use Read again to compare a full re-read before accepting a replacement. The automatic screenshot crop is a rectangular panel heuristic and can miss or clip content. Originals remain available in the crop editor.

For a local lecture, turn on transcription before extraction. Audio runs in a separate phase after OCR to limit peak memory. Whisper Base multilingual INT8 uses CPU inference via sherpa-onnx. Audio is downmixed, low-pass filtered when downsampling and resampled to 16 kHz. Within each slide the app looks for a quiet interval after 14 seconds, with a 25-second cap and 1.1-second overlap for continuous speech. Slide boundaries and sentence breaks are approximate. Summaries use extractive TextRank with OCR term overlap. Verify numbers and clinical detail in the recording. No generative model or remote service is used. PDF + Notes uses a raster summary panel with a searchable slide. Markdown includes full transcript and key sentences. The new app uses a distinct package ID so it can coexist with the old test build.

## Zoom and speech accuracy

Import an authorized local MP4 or M4A via Zoom / Audio. Audio-only files have 90-second chapters. To use existing captions, turn speech off during extraction and attach a UTF-8 VTT or SRT with the same time origin afterwards. Cue start times determine placement. An import replaces transcripts and summaries. A new transcript can also be requested for a previously processed local recording. TXT preserves chronological timestamps. Live mode captures permitted visible slides and optional visible captions. It does not capture call audio.

Whisper Base is included. To try the larger multilingual Small model run `bash small-pack.sh` on a build machine, transfer `build/Whisper-Small-Offline.zip` to the phone and select Install Small on the library screen. No need to unzip it. The app verifies the three model files against pinned SHA-256 digests. Leave at least 430 MB of free space. Switch back to Base for lower memory use. Existing projects are unchanged until you request a new transcript.

## البدء

اختر **فيديو** من الجهاز. إذا كانت الشريحة جزءاً من الشاشة يمكنك تحديد زواياها الأربع قبل الاستخراج. افتح أي شريحة لمراجعتها أو كتابة سؤال أنكي. راجع الشرائح المخفية لاسترجاع أي مرحلة مدموجة. التصدير يضم الشرائح الظاهرة وفق ترتيبها الحالي.

من يوتيوب اختر **مشاركة** ثم SlideExtract Pro، أو الصق الرابط في زر YouTube. يمكنك ربطه بفيديو محفوظ محلياً أو التقاط الشرائح أثناء المشاهدة بإذن مشاركة الشاشة. اختر مشاركة نافذة يوتيوب فقط إن أمكن. عند مشاركة الشاشة كاملة قد تظهر إشعاراتك في الصور. أوقف المشاركة من مؤشر النظام أو الإشعار. لا يوجد تنزيل للفيديو. توقيت الالتقاط المباشر تقديري ويتأثر بالتوقف والإعلانات وتغيير السرعة.

## Local workflow

Choose a local video from a provider supporting persistent access, set the crop and OCR language, then extract. Manual corners override automatic layout tracking. Filmed mode proposes a bright screen from a single preview and waits longer for changes. Use manual adjustment for a dark projector or a moving camera. Final builds hide earlier states only when visual addition and OCR containment agree. Turn off combining to keep every stable step. The motion gate excludes the detected panel margins. A second pass compares the last 20 distinct cropped images with small translation compensation, regional change limits and checks for changed numbers, signs and laterality in OCR. It can miss repetitions or hide small changes. Inspect Hidden to review or restore them. A repeated slide retains its own timestamp and is included in the original slide's transcript. Merge keeps the selected image, moves notes and hides the preceding one.

Export one slide per page, four or six with space for notes, Markdown ZIP with images, or legacy Anki APKG. The note field becomes the flashcard question. Otherwise the first recognized line is used. Inspect OCR numbers, images and text order before relying on them. Protect your exported files separately.

## YouTube links

Paste a watch, youtu.be, shorts, embed or live link, or share plain text from YouTube. The app drops tracking parameters and preserves the start time. Opening the link launches the external player, which normally needs internet. No API credentials, downloads or embedded browser. Pairing assumes the local copy starts at the linked timestamp. Live mode uses Android MediaProjection only with explicit consent and a visible foreground service. Use only material you may capture. Choose the YouTube window, play landscape after the short startup delay, then stop from Android or the notification. Audio is off by default. With explicit audio permission the live mode requests playback only from the YouTube app UID. The microphone is never used. Android or YouTube may block playback capture. Text recognition is deferred until sharing stops so the live player does not have to wait for OCR. Allow the OCR pass to finish, then select Transcribe. The transcript editor updates the matching summary and search index. Temporary 16 kHz mono PCM (~115 MB/hour) stays in private no-backup storage until transcription succeeds or the project is deleted. Use 1× speed for best results. Protected content can appear blank. Full-screen sharing can include private notifications and other windows. Live timestamps are estimates based on elapsed time and the selected playback rate. They drift during ads, seeks and pauses. Live processing ends after four hours or at a safety stop and cannot be resumed. Local processing supports pause and resume.

## Build

Install JDK 17, Android SDK platform 35, build-tools 35.0.0, Gradle 8.11.1 and DejaVu Sans. Set ANDROID_HOME. On Linux run these commands from the repository root.

```sh
bash prepare.sh
gradle testDebugUnitTest assembleDebug
```

The preparation script fetches six tessdata 4.1.0 models, the sherpa-onnx AAR and the Whisper model bundle during **build**, checks SHA-256 and copies DejaVu Sans. Set SLIDE_FONT to override the local TTF path. Dependencies and models require internet on the build machine once. The APK contains all required models. Whisper Small is optional. No INTERNET permission. No analytics, cloud OCR or microphone recording. The Room database, images and OCR files use the app's no-backup directory. Exports and external players are controlled by the user. The debug build is for testing. Use your own private signing key for distribution and updates.

Output is build/outputs/apk/debug/SlideExtract-debug.apk. For a device test install ffmpeg with drawtext and libx264, then run

```sh
bash fixture.sh
gradle connectedDebugAndroidTest
```

The device test uses a synthetic nine-second lecture. It checks decoding, stable states, OCR, index lookup and export containers. It does not certify performance on long videos, Arabic copy order in all PDF readers, deck import, or YouTube screen sharing. Verify those on target devices.

## Limitations

This build samples decoded YUV frames on CPU with MediaMetadataRetriever fallback. Codec support, speed and thermal behavior depend on the device. Changing layouts and PiP use motion and edge heuristics. Aggressive motion can hide real changes, and short slides may be missed. No guaranteed recovery of glare, hidden pixels, moving-camera stabilization or automatic speaker detection. Ink saver and whiteboard contrast are optional PDF-only transformations. They can alter diagnostic images. Use the standard PDF to preserve source colors. Verify before deleting source files. Large exports should stay in the foreground. The APK is an early test build.

## Third-party components

Tesseract4Android, Tesseract language data and PDFBox use Apache 2.0. The DejaVu font license and Apache license are included under src/main/assets. See the upstream projects for dependency notices.

Run `bash fixture.sh` before `gradle connectedDebugAndroidTest`. CI additionally builds a test-only Small pack to verify installation, model loading and transcription of simulated player audio. Set `TEST_SMALL=true` to include that large fixture locally. A CI-only emulator test opens the app, exercises the system consent UI, displays synthetic static slides, stops sharing and checks the resulting files. Real third-party apps and protected meetings are not part of this test.

For a smaller ARM64-only package run `gradle -Pphone assembleDebug`. Use the default build for x86_64 emulator tests.
