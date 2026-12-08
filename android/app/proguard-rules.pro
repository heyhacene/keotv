# Règles R8 / ProGuard pour KeoTV

-keepattributes SourceFile,LineNumberTable,Signature,*Annotation*
-renamesourcefileattribute SourceFile

# Gson
-keep class com.google.gson.** { *; }

# Glide
-keep public class * implements com.bumptech.glide.module.GlideModule
-keep class * extends com.bumptech.glide.module.AppGlideModule {
    <init>(...);
}

# Modèles internes KeoTV
-keep class fr.keo.tv.KeoDatabase$* { *; }
-keep class fr.keo.tv.XtreamClient$* { *; }
