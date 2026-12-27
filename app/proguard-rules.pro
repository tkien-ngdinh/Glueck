# Keep rules for R8. Hilt, Room and Firebase ship consumer rules; the entries below cover what is
# reached by reflection or from native code.

-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,SourceFile,LineNumberTable

# Hilt / WorkManager workers are created by class name.
-keep class * extends androidx.work.ListenableWorker { <init>(android.content.Context, androidx.work.WorkerParameters); }

# Room generated implementations are loaded by name.
-keep class * extends androidx.room.RoomDatabase { <init>(); }

# Firebase maps documents onto classes by reflection.
-keepclassmembers class * {
    @com.google.firebase.firestore.PropertyName <fields>;
    @com.google.firebase.firestore.PropertyName <methods>;
}

# LiveKit and WebRTC are called back from native code.
-keep class livekit.** { *; }
-keep class io.livekit.** { *; }
-dontwarn livekit.**
-dontwarn io.livekit.**

# MapLibre native bindings.
-keep class org.maplibre.android.** { *; }
-dontwarn org.maplibre.**

# ML Kit text recognition and barcode scanning.
-keep class com.google.mlkit.** { *; }
-keep class com.google.android.gms.internal.mlkit_** { *; }
-dontwarn com.google.mlkit.**
