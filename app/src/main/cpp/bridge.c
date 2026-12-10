// Placeholder: proves the NDK toolchain end-to-end (AGP externalNativeBuild ->
// libmmplayer_mpv.so for all four ABIs). Replaced by the real JNI bridge in P0;
// the Kotlin side declares its externals in com.mmplayer.android.player.MpvNative.
#include <jni.h>

JNIEXPORT jint JNICALL
Java_com_mmplayer_android_player_MpvNative_nativeAbiVersion(JNIEnv *env, jclass cls) {
    (void)env;
    (void)cls;
    return 1;
}