// JNI bridge between libmpv (music profile) and the Kotlin engine.
// Interface contract: docs/JNI_CONTRACT.md.
//
//   bridge.c      JNI entry points, handle table, error cache, wakeup callback
//   mpv_json.c    growable buffer + mpv_node -> JSON encoder
//   mpv_events.c  mpv_event -> JSON serializer
//
// Handles: nativeCreate() returns an opaque jlong token (slot id, >= 1; 0 =
// failure). A fixed table of MPV_MAX_HANDLES slots maps token <-> mpv_handle*
// under one pthread mutex; every entry point is safe from any thread.
// nativeWaitEvent() is pump-thread-only per the contract.
//
// Error cache: per-slot text of the last failure (mpv_error_string of a failed
// command/set/get/observe call, or the text of a LOG event at level
// error/fatal). Cleared on create and on every start-file event so an
// end-file "error" reflects the current file. nativeErrorString() exposes it.
//
// Wakeup: JNI_OnLoad caches the JavaVM and a global ref + static method id of
// com.mmplayer.android.player.MpvNative.onMpvWakeup()V. nativeSetWakeupCallback
// wires mpv_set_wakeup_callback; the callback attaches the calling mpv thread
// (if needed) and invokes the static method.
//
// Log messages: mpv_request_log_messages(h, "warn") at create time (desktop
// mod_mpv.cpp parity) so LOG events reach the pump.

#include <jni.h>
#include <mpv/client.h>

#include <android/log.h>
#include <pthread.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "mpv_events.h"
#include "mpv_json.h"

#define BRIDGE_TAG        "mmplayer-bridge"
#define MPV_ABI_VERSION   1
#define MPV_MAX_HANDLES   16
#define MPV_ERR_BUF       256  // per-slot error cache size (truncated)
#define MPV_LOG_MIN_LEVEL "warn"

#define BRIDGE_LOGW(...) __android_log_print(ANDROID_LOG_WARN, BRIDGE_TAG, __VA_ARGS__)

// ------------------------------------------------------------ handle table

typedef struct {
    int         in_use;
    mpv_handle *h;
    int64_t     id;                 // jlong token from nativeCreate (>= 1)
    char        error[MPV_ERR_BUF]; // last error text; "" = none
} bridge_slot;

static bridge_slot     g_slots[MPV_MAX_HANDLES];
static pthread_mutex_t g_table = PTHREAD_MUTEX_INITIALIZER;
static int64_t         g_next_id = 1;

// JNI_OnLoad cache for the wakeup path.
static JavaVM   *g_vm;
static jclass    g_wakeup_cls;  // global ref: com/mmplayer/android/player/MpvNative
static jmethodID g_wakeup_mid;  // onMpvWakeup()V

// slot_find_* / slot_error_set* require g_table to be held.

static bridge_slot *slot_find_by_id(int64_t id) {
    for (int i = 0; i < MPV_MAX_HANDLES; i++)
        if (g_slots[i].in_use && g_slots[i].id == id) return &g_slots[i];
    return NULL;
}

static bridge_slot *slot_find_free(void) {
    for (int i = 0; i < MPV_MAX_HANDLES; i++)
        if (!g_slots[i].in_use) return &g_slots[i];
    return NULL;
}

// Reverse direction of the handle map (mpv_handle* -> slot). No JNI entry
// point needs it today (all take the token), kept per the contract's
// "mpv_handle* <-> jlong" mapping.
__attribute__((unused)) static bridge_slot *slot_find_by_handle(mpv_handle *h) {
    for (int i = 0; i < MPV_MAX_HANDLES; i++)
        if (g_slots[i].in_use && g_slots[i].h == h) return &g_slots[i];
    return NULL;
}

// Re-validate a slot after an mpv call that may have raced with destroy.
static bridge_slot *slot_revalidate(int idx, int64_t id) {
    bridge_slot *s = &g_slots[idx];
    return (s->in_use && s->id == id) ? s : NULL;
}

static void slot_error_set(bridge_slot *s, const char *text) {
    snprintf(s->error, sizeof s->error, "%s", text ? text : "");
}

// Look up the slot by token; snapshot (idx, handle) for later revalidation.
// Returns NULL when the token is unknown.
static mpv_handle *bridge_lookup(int64_t id, int *idx_out) {
    pthread_mutex_lock(&g_table);
    bridge_slot *s = slot_find_by_id(id);
    int idx = -1;
    mpv_handle *h = NULL;
    if (s) {
        idx = (int)(s - g_slots);
        h = s->h;
    }
    pthread_mutex_unlock(&g_table);
    *idx_out = idx;
    return h;
}

// Store error text in the slot (revalidating idx/id under the lock).
static void bridge_cache_error(int idx, int64_t id, const char *text) {
    pthread_mutex_lock(&g_table);
    bridge_slot *s = slot_revalidate(idx, id);
    if (s) slot_error_set(s, text);
    pthread_mutex_unlock(&g_table);
}

// Copy the slot's error text out ("" when the slot is gone).
static void bridge_copy_error(int idx, int64_t id, char *out, size_t cap) {
    pthread_mutex_lock(&g_table);
    bridge_slot *s = slot_revalidate(idx, id);
    if (s) snprintf(out, cap, "%s", s->error);
    else out[0] = '\0';
    pthread_mutex_unlock(&g_table);
}

// ------------------------------------------------------------ wakeup path

static void wakeup_resolve(JNIEnv *env) {
    if (g_wakeup_cls && g_wakeup_mid) return;
    jclass local = (*env)->FindClass(env, "com/mmplayer/android/player/MpvNative");
    if (!local) {
        (*env)->ExceptionClear(env); // retried from nativeSetWakeupCallback
        return;
    }
    g_wakeup_cls = (jclass)(*env)->NewGlobalRef(env, local);
    (*env)->DeleteLocalRef(env, local);
    g_wakeup_mid = (*env)->GetStaticMethodID(env, g_wakeup_cls, "onMpvWakeup", "()V");
    if (!g_wakeup_mid) {
        (*env)->ExceptionClear(env);
        BRIDGE_LOGW("onMpvWakeup()V not found on MpvNative");
    }
}

static void bridge_wakeup_cb(void *ud) {
    (void)ud;
    JavaVM *vm = g_vm;
    if (!vm) return;
    JNIEnv *env = NULL;
    int st = (*vm)->GetEnv(vm, (void **)&env, JNI_VERSION_1_6);
    if (st == JNI_EDETACHED) {
        if ((*vm)->AttachCurrentThread(vm, &env, NULL) != JNI_OK) return;
        // Stay attached: mpv's wakeup threads are long-lived and per-call
        // attach/detach would thrash; the attached set is bounded by mpv.
    } else if (st != JNI_OK || !env) {
        return;
    }
    jclass cls = g_wakeup_cls;
    jmethodID mid = g_wakeup_mid;
    if (!cls || !mid) return;
    (*env)->CallStaticVoidMethod(env, cls, mid);
    if ((*env)->ExceptionCheck(env)) (*env)->ExceptionClear(env);
}

// ------------------------------------------------------------------- JNI

JNIEXPORT jint JNICALL
Java_com_mmplayer_android_player_MpvNative_nativeAbiVersion(JNIEnv *env, jclass cls) {
    (void)env;
    (void)cls;
    return MPV_ABI_VERSION;
}

JNIEXPORT jlong JNICALL
Java_com_mmplayer_android_player_MpvNative_nativeCreate(JNIEnv *env, jclass cls,
                                                        jobjectArray options) {
    (void)cls;
    jsize n = options ? (*env)->GetArrayLength(env, options) : 0;

    // Reserve the slot first so the token is known before mpv_create().
    pthread_mutex_lock(&g_table);
    bridge_slot *slot = slot_find_free();
    if (!slot) {
        pthread_mutex_unlock(&g_table);
        BRIDGE_LOGW("nativeCreate: no free slot (max %d)", MPV_MAX_HANDLES);
        return 0;
    }
    int64_t id = g_next_id++;
    slot->in_use = 1;
    slot->h = NULL;
    slot->id = id;
    slot->error[0] = '\0';
    pthread_mutex_unlock(&g_table);

    // Snapshot the "name=value" options as C strings.
    const char **opts = calloc((size_t)(n > 0 ? n : 1), sizeof(*opts));
    jstring *elems = calloc((size_t)(n > 0 ? n : 1), sizeof(*elems));
    if (!opts || !elems) {
        free(opts);
        free(elems);
        pthread_mutex_lock(&g_table);
        slot->in_use = 0;
        pthread_mutex_unlock(&g_table);
        return 0;
    }
    jsize n_opts = 0;
    for (jsize i = 0; i < n; i++) {
        jstring e = (jstring)(*env)->GetObjectArrayElement(env, options, i);
        if (!e) continue; // null element: skip
        const char *s = (*env)->GetStringUTFChars(env, e, NULL);
        if (!s) {
            (*env)->DeleteLocalRef(env, e);
            continue;
        }
        elems[n_opts] = e;
        opts[n_opts++] = s;
    }

    mpv_handle *h = mpv_create();
    if (!h) BRIDGE_LOGW("nativeCreate: mpv_create failed");

    int err = 0;
    if (h) {
        for (jsize i = 0; i < n_opts; i++) {
            const char *opt = opts[i];
            const char *eq = strchr(opt, '=');
            if (!eq) {
                err = mpv_set_option_string(h, opt, ""); // option without value
            } else {
                size_t namelen = (size_t)(eq - opt);
                char *name = malloc(namelen + 1);
                if (!name) {
                    err = MPV_ERROR_NOMEM;
                    break;
                }
                memcpy(name, opt, namelen);
                name[namelen] = '\0';
                err = mpv_set_option_string(h, name, eq + 1);
                free(name);
                if (err < 0) break;
            }
        }
        if (err >= 0) err = mpv_initialize(h);
        if (err >= 0) mpv_request_log_messages(h, MPV_LOG_MIN_LEVEL);
    }

    for (jsize i = 0; i < n_opts; i++) {
        (*env)->ReleaseStringUTFChars(env, elems[i], opts[i]);
        (*env)->DeleteLocalRef(env, elems[i]);
    }
    free(opts);
    free(elems);

    if (err < 0) {
        const char *msg = mpv_error_string(err);
        BRIDGE_LOGW("nativeCreate: failed: %s (%d)", msg, err);
        if (h) mpv_terminate_destroy(h);
        // The slot is still exclusively owned by this call (in_use = 1 since
        // reservation), so writing through `slot` is safe.
        pthread_mutex_lock(&g_table);
        slot->h = NULL;
        slot_error_set(slot, msg);
        slot->in_use = 0;
        pthread_mutex_unlock(&g_table);
        return 0;
    }

    pthread_mutex_lock(&g_table);
    slot->h = h;
    pthread_mutex_unlock(&g_table);
    return (jlong)id;
}

JNIEXPORT jstring JNICALL
Java_com_mmplayer_android_player_MpvNative_nativeErrorString(JNIEnv *env, jclass cls,
                                                             jlong handle) {
    (void)cls;
    char buf[MPV_ERR_BUF];
    pthread_mutex_lock(&g_table);
    bridge_slot *s = slot_find_by_id(handle);
    if (s) {
        snprintf(buf, sizeof buf, "%s", s->error);
    } else {
        snprintf(buf, sizeof buf, "invalid handle %lld", (long long)handle);
    }
    pthread_mutex_unlock(&g_table);
    return (*env)->NewStringUTF(env, buf);
}

JNIEXPORT void JNICALL
Java_com_mmplayer_android_player_MpvNative_nativeDestroy(JNIEnv *env, jclass cls,
                                                         jlong handle) {
    (void)env;
    (void)cls;
    pthread_mutex_lock(&g_table);
    bridge_slot *s = slot_find_by_id(handle);
    if (!s) return;
    mpv_handle *h = s->h;
    s->in_use = 0;
    s->h = NULL;
    s->error[0] = '\0';
    pthread_mutex_unlock(&g_table);
    if (!h) return;
    // Stop wakeup callbacks before teardown (desktop mod_mpv.cpp pattern).
    mpv_set_wakeup_callback(h, NULL, NULL);
    mpv_terminate_destroy(h);
}

JNIEXPORT jstring JNICALL
Java_com_mmplayer_android_player_MpvNative_nativeCommand(JNIEnv *env, jclass cls,
                                                         jlong handle, jobjectArray args) {
    (void)cls;
    int idx;
    mpv_handle *h = bridge_lookup(handle, &idx);
    if (!h) return NULL;

    jsize n = args ? (*env)->GetArrayLength(env, args) : 0;
    const char **argv = calloc((size_t)n + 1, sizeof(*argv));
    jstring *elems = calloc((size_t)(n > 0 ? n : 1), sizeof(*elems));
    if (!argv || !elems) {
        free(argv);
        free(elems);
        return NULL;
    }
    for (jsize i = 0; i < n; i++) {
        jstring e = (jstring)(*env)->GetObjectArrayElement(env, args, i);
        if (!e) {
            argv[i] = ""; // null element: empty arg
            continue;
        }
        const char *s = (*env)->GetStringUTFChars(env, e, NULL);
        if (!s) {
            (*env)->DeleteLocalRef(env, e);
            argv[i] = "";
            continue;
        }
        elems[i] = e;
        argv[i] = s;
    }
    argv[n] = NULL;

    mpv_node result;
    result.format = MPV_FORMAT_NONE;
    int err = mpv_command_ret(h, argv, &result); // result node on success

    for (jsize i = 0; i < n; i++) {
        if (elems[i]) {
            (*env)->ReleaseStringUTFChars(env, elems[i], argv[i]);
            (*env)->DeleteLocalRef(env, elems[i]);
        }
    }
    free(argv);
    free(elems);

    if (err < 0) {
        mpv_free_node_contents(&result); // no-op on failure, kept safe
        bridge_cache_error(idx, handle, mpv_error_string(err));
        return NULL;
    }
    // Encode the result node. Commands without a result (loadfile/stop/seek —
    // NONE) encode as "null", so Kotlin can tell "success, no result" (non-null
    // "null") from "command failed" (null); see docs/JNI_CONTRACT.md.
    char *json = mpv_node_to_json_alloc(&result);
    mpv_free_node_contents(&result);
    if (!json) return NULL;
    jstring out = (*env)->NewStringUTF(env, json);
    free(json);
    return out;
}

JNIEXPORT jint JNICALL
Java_com_mmplayer_android_player_MpvNative_nativeSetPropertyString(JNIEnv *env, jclass cls,
                                                                   jlong handle, jstring name,
                                                                   jstring value) {
    (void)cls;
    int idx;
    mpv_handle *h = bridge_lookup(handle, &idx);
    if (!h) return -1; // invalid handle

    const char *cn = (*env)->GetStringUTFChars(env, name, NULL);
    const char *cv = (*env)->GetStringUTFChars(env, value, NULL);
    int err = mpv_set_property_string(h, cn ? cn : "", cv ? cv : "");
    if (cn) (*env)->ReleaseStringUTFChars(env, name, cn);
    if (cv) (*env)->ReleaseStringUTFChars(env, value, cv);

    if (err < 0) bridge_cache_error(idx, handle, mpv_error_string(err));
    return (jint)err;
}

JNIEXPORT jstring JNICALL
Java_com_mmplayer_android_player_MpvNative_nativeGetPropertyString(JNIEnv *env, jclass cls,
                                                                   jlong handle, jstring name) {
    (void)cls;
    int idx;
    mpv_handle *h = bridge_lookup(handle, &idx);
    if (!h) return NULL;

    const char *cn = (*env)->GetStringUTFChars(env, name, NULL);
    mpv_node node;
    node.format = MPV_FORMAT_NONE;
    int err = mpv_get_property(h, cn ? cn : "", MPV_FORMAT_NODE, &node);
    if (cn) (*env)->ReleaseStringUTFChars(env, name, cn);

    if (err < 0) {
        // Includes MPV_ERROR_PROPERTY_UNAVAILABLE -> null per contract.
        bridge_cache_error(idx, handle, mpv_error_string(err));
        return NULL;
    }
    char *json = mpv_node_to_json_alloc(&node); // NONE encodes as "null"
    mpv_free_node_contents(&node);
    if (!json) return NULL;
    jstring out = (*env)->NewStringUTF(env, json);
    free(json);
    return out;
}

JNIEXPORT jint JNICALL
Java_com_mmplayer_android_player_MpvNative_nativeObserveProperty(JNIEnv *env, jclass cls,
                                                                 jlong handle, jstring name,
                                                                 jlong obsId) {
    (void)cls;
    int idx;
    mpv_handle *h = bridge_lookup(handle, &idx);
    if (!h) return -1; // invalid handle

    const char *cn = (*env)->GetStringUTFChars(env, name, NULL);
    int err = mpv_observe_property(h, (uint64_t)obsId, cn ? cn : "", MPV_FORMAT_NODE);
    if (cn) (*env)->ReleaseStringUTFChars(env, name, cn);

    if (err < 0) bridge_cache_error(idx, handle, mpv_error_string(err));
    return (jint)err;
}

JNIEXPORT jstring JNICALL
Java_com_mmplayer_android_player_MpvNative_nativeWaitEvent(JNIEnv *env, jclass cls,
                                                           jlong handle, jlong timeoutMs) {
    (void)cls;
    int idx;
    mpv_handle *h = bridge_lookup(handle, &idx);
    if (!h) return NULL;

    // Copy the error cache before waiting so end-file can read it (pump drains
    // in a loop, so errors logged in earlier iterations are already cached).
    char errbuf[MPV_ERR_BUF];
    bridge_copy_error(idx, handle, errbuf, sizeof errbuf);

    mpv_event *ev = mpv_wait_event(h, (double)timeoutMs / 1000.0);
    if (!ev || ev->event_id == MPV_EVENT_NONE) return NULL;

    char *json = mpv_event_to_json(ev, errbuf);

    // start-file clears the cache so end-file "error" reflects the current file.
    if (ev->event_id == MPV_EVENT_START_FILE) {
        bridge_cache_error(idx, handle, "");
    } else if (ev->event_id == MPV_EVENT_LOG_MESSAGE && ev->data) {
        // LOG events at level error/fatal also feed the cache.
        const mpv_event_log_message *lm = ev->data;
        if (lm->log_level > MPV_LOG_LEVEL_NONE && lm->log_level <= MPV_LOG_LEVEL_ERROR)
            bridge_cache_error(idx, handle, lm->text ? lm->text : "");
    }

    if (!json) return NULL;
    jstring out = (*env)->NewStringUTF(env, json);
    free(json);
    return out;
}

JNIEXPORT void JNICALL
Java_com_mmplayer_android_player_MpvNative_nativeSetWakeupCallback(JNIEnv *env, jclass cls,
                                                                   jlong handle) {
    (void)cls;
    int idx;
    mpv_handle *h = bridge_lookup(handle, &idx);
    (void)idx;
    if (!h) return;
    wakeup_resolve(env); // retry in case JNI_OnLoad's FindClass failed
    mpv_set_wakeup_callback(h, bridge_wakeup_cb, NULL);
}

// ---------------------------------------------------------------- JNI_OnLoad

JNIEXPORT jint JNI_OnLoad(JavaVM *vm, void *reserved) {
    (void)reserved;
    g_vm = vm;
    JNIEnv *env = NULL;
    if ((*vm)->GetEnv(vm, (void **)&env, JNI_VERSION_1_6) != JNI_OK) return JNI_ERR;
    wakeup_resolve(env); // class is loaded (we are inside its <clinit>)
    return JNI_VERSION_1_6;
}