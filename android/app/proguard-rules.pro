# Keep Kotlinx Serialization runtime metadata cleanly alongside library consumer rules.
-keepattributes *Annotation*, InnerClasses, Signature
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class com.duelarena.** {
    *** Companion;
}
-keepclassmembers class com.duelarena.**$$serializer {
    *** INSTANCE;
}
