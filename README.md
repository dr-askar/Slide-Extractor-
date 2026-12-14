# SlideExtract Study 0.2

Early Android prototype for turning local lecture videos into study material. Kotlin, Compose Material 3, Room FTS4, MediaCodec, Tesseract and PDFBox. English and Arabic interface. Android 10+, 64-bit ARM or x86.

## الإصدار 0.2

نسخة مستقلة عن التطبيق السابق. اختر لغات النص الظاهر في الشريحة، ثم فعّل تفريغ الصوت وحدّد لغة المحاضر إن كنت تعرفها. افتح الشريحة بعد التحليل للاختيار بين الصورة والخلاصة والتفريغ. الخلاصة تنتقي جملاً من التفريغ الآلي، وقد تخطئ في أرقام أو كلمات طبية. خيار PDF + Notes يضع الخلاصة بجانب الشريحة، وMarkdown يحتوي التفريغ. يمكن استيراد عدة لقطات شاشة دفعة واحدة وتصحيح القص التلقائي من كل شريحة.

## Study features

Choose one to three OCR languages (Arabic, English, German, French, Spanish, Turkish). Arabic, English and German use tessdata_best. Low-confidence results are retried with a contrast-enhanced, scaled copy. The automatic screenshot crop is a rectangular panel heuristic and can miss or clip content. Originals remain available in the crop editor.

For a local lecture, turn on transcription before extraction. Audio runs in a separate phase after OCR to limit peak memory. Whisper Tiny multilingual INT8 uses CPU inference via sherpa-onnx. Audio is downmixed and sampled at 16 kHz, grouped by visible slide timestamps, then processed in chunks up to 23 seconds. Slide boundaries and sentence breaks are approximate. Summaries use extractive TextRank with OCR term overlap. Verify numbers and clinical detail in the recording. No generative model or remote service is used. PDF + Notes uses a raster summary panel with a searchable slide. Markdown includes full transcript and key sentences. The new app uses a distinct package ID so it can coexist with the old test build.

## البدء

اختر **فيديو** من الجهاز. إذا كانت الشريحة جزءاً من الشاشة يمكنك تحديد زواياها الأربع قبل الاستخراج. افتح أي شريحة لمراجعتها أو كتابة سؤال أنكي. راجع الشرائح المخفية لاسترجاع أي مرحلة مدموجة. التصدير يضم الشرائح الظاهرة وفق ترتيبها الحالي.

من يوتيوب اختر **مشاركة** ثم SlideExtract Pro، أو الصق الرابط في زر YouTube. يمكنك ربطه بفيديو محفوظ محلياً أو التقاط الشرائح أثناء المشاهدة بإذن مشاركة الشاشة. اختر مشاركة نافذة يوتيوب فقط إن أمكن. عند مشاركة الشاشة كاملة قد تظهر إشعاراتك في الصور. أوقف المشاركة من مؤشر النظام أو الإشعار. لا يوجد تنزيل للفيديو. توقيت الالتقاط المباشر تقديري ويتأثر بالتوقف والإعلانات وتغيير السرعة.

## Local workflow

Choose a local video from a provider supporting persistent access, set the crop and OCR language, then extract. Manual corners override automatic layout tracking. Filmed mode proposes a bright screen from a single preview and waits longer for changes. Use manual adjustment for a dark projector or a moving camera. Final builds hide earlier states only when visual addition and OCR containment agree. Turn off combining to keep every stable step. Hidden slides can be restored. Merge keeps the selected image, moves notes and hides the preceding one.

Export one slide per page, four or six with space for notes, Markdown ZIP with images, or legacy Anki APKG. The note field becomes the flashcard question. Otherwise the first recognized line is used. Inspect OCR numbers, images and text order before relying on them. Protect your exported files separately.

## YouTube links

Paste a watch, youtu.be, shorts, embed or live link, or share plain text from YouTube. The app drops tracking parameters and preserves the start time. Opening the link launches the external player, which normally needs internet. No API credentials, downloads or embedded browser. Pairing assumes the local copy starts at the linked timestamp. Live mode uses Android MediaProjection only with explicit consent and a visible foreground service. Use only material you may capture. Choose the YouTube window, play landscape after the short startup delay, then stop from Android or the notification. Audio is off by default. With explicit audio permission the live mode requests playback only from the YouTube app UID. The microphone is never used. Android or YouTube may block playback capture. Stop sharing then select Transcribe. Temporary 16 kHz mono PCM (~115 MB/hour) stays in private no-backup storage until transcription succeeds or the project is deleted. Use 1× speed for best results. Protected content can appear blank. Full-screen sharing can include private notifications and other windows. Live timestamps are estimates based on elapsed time and the selected playback rate. They drift during ads, seeks and pauses. Live processing ends after four hours or at a safety stop and cannot be resumed. Local processing supports pause and resume.

## Build

Install JDK 17, Android SDK platform 35, build-tools 35.0.0, Gradle 8.11.1 and DejaVu Sans. Set ANDROID_HOME. On Linux run these commands from the repository root.

```sh
bash prepare.sh
gradle testDebugUnitTest assembleDebug
```

The preparation script fetches six tessdata 4.1.0 models, the sherpa-onnx AAR and the Whisper model bundle during **build**, checks SHA-256 and copies DejaVu Sans. Set SLIDE_FONT to override the local TTF path. Dependencies and models require internet on the build machine once. The APK contains all models. No INTERNET permission. No analytics, cloud OCR or microphone recording. The Room database, images and OCR files use the app's no-backup directory. Exports and external players are controlled by the user. The debug build is for testing. Use your own private signing key for distribution and updates.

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

For a smaller ARM64-only package run `gradle -Pphone assembleDebug`. Use the default build for x86_64 emulator tests.
