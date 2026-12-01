# ==============================================================================
# LANline R8 / ProGuard Rules
# ==============================================================================

# Preserve metadata required by Kotlinx Serialization and Room
-keepattributes *Annotation*, InnerClasses, Signature, EnclosingMethod

# ------------------------------------------------------------------------------
# Kotlinx Serialization
# ------------------------------------------------------------------------------
-dontnote kotlinx.serialization.AnnotationsKt

-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.lanline.app.**$$serializer { *; }
-keepclassmembers class com.lanline.app.** {
    *** Companion;
}
-keepclasseswithmembers class com.lanline.app.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Preserve enums used in Room storage and JSON serialization (valueOf / names)
-keepclassmembers enum com.lanline.app.domain.model.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# ------------------------------------------------------------------------------
# Embedded Go tsnet bridge (gomobile JNI bindings + callbacks)
# ------------------------------------------------------------------------------
-keep class go.** { *; }
-keep class lanlinetsnet.** { *; }
-keep class * implements lanlinetsnet.StatusCallback { *; }

# ------------------------------------------------------------------------------
# Offline PDF text extraction (pdfbox-android)
# ------------------------------------------------------------------------------
-keep class com.tom_roush.pdfbox.android.PDFBoxResourceLoader { *; }
-keep class com.tom_roush.pdfbox.pdmodel.encryption.StandardSecurityHandler { *; }
-keep class com.tom_roush.pdfbox.pdmodel.encryption.SecurityHandlerFactory { *; }
# Optional JPEG2000 image filter dependency in pdfbox-android (unused for text extraction)
-dontwarn com.gemalto.jp2.JP2Decoder
