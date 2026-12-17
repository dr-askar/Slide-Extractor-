-keep class pro.slide.LocalWriter { *; }
-keep class com.k2fsa.sherpa.onnx.** { *; }
-keep class com.googlecode.tesseract.android.** { *; }
-keep class com.tom_roush.pdfbox.** { *; }
# Optional PDFBox JPEG2000 codec. Our exporter embeds JPEG/PNG only.
-dontwarn com.gemalto.jp2.JP2Decoder
-dontwarn com.gemalto.jp2.JP2Encoder
