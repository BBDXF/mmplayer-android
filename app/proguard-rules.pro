# QuickJS wrapper: native (JNI) code looks up Java classes/methods/fields by name,
# and JS host bridge callbacks (JSCallFunction etc.) are invoked from native.
-keep class com.whl.quickjs.** { *; }
-keep interface com.whl.quickjs.** { *; }
-keep class wang.harlon.quickjs.** { *; }
-keepclasseswithmembernames class * { native <methods>; }
# Host bridge lambdas implement JSCallFunction; keep implementations' call method.
-keep class * implements com.whl.quickjs.wrapper.JSCallFunction { *; }

# libmmplayer_mpv bridge (docs/JNI_CONTRACT.md + src/main/cpp/bridge.c): JNI_OnLoad does
# FindClass("com/mmplayer/android/player/MpvNative") and caches the static onMpvWakeup()
# for mpv's wakeup thread (CallStaticVoidMethod). The native-methods rule above keeps the
# Java_* entries, but onMpvWakeup() is plain Kotlin with no Java callers — R8 would
# otherwise remove/rename it and break the wakeup callback.
-keep class com.mmplayer.android.player.MpvNative { *; }

# Gson: models are (de)serialised reflectively by field name (plugins, QueueSnapshot, secret store).
-keepattributes Signature, *Annotation*, InnerClasses, EnclosingMethod
-keep class com.mmplayer.android.plugins.** { <fields>; <init>(...); }
-keep class com.mmplayer.android.player.QueueSnapshot { <fields>; <init>(...); }
-keep class com.google.gson.reflect.TypeToken { *; }
-keep class * extends com.google.gson.reflect.TypeToken
-keep class com.google.gson.stream.** { *; }

# Room (generated impls are located by name via Class.forName).
-keep class * extends androidx.room.RoomDatabase { <init>(...); }
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao interface * { *; }
-keep @androidx.room.Dao class * { *; }

# Android components / WorkManager (instantiated reflectively with (Context, WorkerParameters)).
-keep class com.mmplayer.android.player.PlaybackService { *; }
-keep class * extends androidx.work.ListenableWorker { <init>(android.content.Context, androidx.work.WorkerParameters); }

-dontwarn okhttp3.internal.platform.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn javax.annotation.**
