# Tight keep rules for kotlinx.serialization and @Serializable phone models/routes.
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt

-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}

-keep,includedescriptorclasses @kotlinx.serialization.Serializable class tech.printbuddy.mobile.phone.** { *; }
-keep,includedescriptorclasses class tech.printbuddy.mobile.phone.**$$serializer { *; }
-keepclassmembers @kotlinx.serialization.Serializable class tech.printbuddy.mobile.phone.** {
    *** Companion;
}
-keepclasseswithmembers class tech.printbuddy.mobile.phone.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Preserve token-gated WebView download bridge callbacks under R8.
-keepclassmembers class tech.printbuddy.mobile.phone.ui.webimport.** {
    @android.webkit.JavascriptInterface <methods>;
}
