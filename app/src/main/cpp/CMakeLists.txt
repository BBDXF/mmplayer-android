# JNI bridge for libmpv (music profile). The prebuilt libmpv.so per ABI lives
# in ../../jniLibs/<abi>/ and is packaged by AGP; the bridge links against it
# by full path so the SONAME (libmpv.so) resolves at runtime from the APK.
cmake_minimum_required(VERSION 3.22.1)
project(mmplayer_mpv C)

add_library(mmplayer_mpv SHARED bridge.c)

target_include_directories(mmplayer_mpv PRIVATE
    ${CMAKE_CURRENT_SOURCE_DIR}/include)

target_link_libraries(mmplayer_mpv
    ${CMAKE_CURRENT_SOURCE_DIR}/../jniLibs/${ANDROID_ABI}/libmpv.so
    android
    log)