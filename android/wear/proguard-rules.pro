# Keep Navigation 3 serializable route keys.
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class tech.printbuddy.mobile.wear.ui.WearRoute** { *; }
-keep,includedescriptorclasses class tech.printbuddy.mobile.wear.ui.WearRoute**$$serializer { *; }
-keepclassmembers class tech.printbuddy.mobile.wear.ui.WearRoute** {
    *** Companion;
}
-keepclasseswithmembers class tech.printbuddy.mobile.wear.ui.WearRoute** {
    kotlinx.serialization.KSerializer serializer(...);
}
