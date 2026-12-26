#include <jni.h>
#include <dlfcn.h>
#include <malloc.h>
#include <stdlib.h>
#include <stdio.h>
#include <time.h>
#include <locale.h>
#include <atomic>
#include <string>
#include <vector>

#include <mpv/client.h>

#include <pthread.h>

extern "C" {
    #include <libavcodec/jni.h>
}

#include "log.h"
#include "jni_utils.h"
#include "event.h"

JavaVM *g_vm;
mpv_handle *g_mpv;
std::atomic<bool> g_event_thread_request_exit(false);

static pthread_t event_thread_id;

static void prepare_environment(JNIEnv *env) {
    setlocale(LC_NUMERIC, "C");

    env->GetJavaVM(&g_vm);
    av_jni_set_java_vm(g_vm, NULL);

    init_methods_cache(env);
}

jni_func(void, create) {
    if (g_mpv)
        die("mpv is already initialized");

    prepare_environment(env);

    g_mpv = mpv_create();
    if (!g_mpv)
        die("context init failed");

    mpv_request_log_messages(g_mpv, "terminal-default");
}

jni_func(void, init) {
    if (!g_mpv)
        die("mpv is not created");

    if (mpv_initialize(g_mpv) < 0)
        die("mpv init failed");

    mpv_hook_add(g_mpv, 0, "on_preloaded", 50);

    g_event_thread_request_exit = false;
    if (pthread_create(&event_thread_id, NULL, event_thread, NULL) != 0)
        die("thread create failed");
    pthread_setname_np(event_thread_id, "event_thread");
}

static void purge_native_heap_pages() {
    using mallopt_fn = int (*)(int, int);
    static mallopt_fn fn = reinterpret_cast<mallopt_fn>(dlsym(RTLD_DEFAULT, "mallopt"));
    if (fn)
        fn(M_PURGE, 0);
}

jni_func(void, destroy) {
    // poke event thread and wait for it to exit
    g_event_thread_request_exit = true;
    mpv_wakeup(g_mpv);
    pthread_join(event_thread_id, NULL);

    mpv_terminate_destroy(g_mpv);
    g_mpv = NULL;
    purge_native_heap_pages();
}

jni_func(jint, commandAsync, jlong request_id, jobjectArray jarray) {
    CHECK_MPV_INIT();

    const jsize len = env->GetArrayLength(jarray);
    std::vector<std::string> utf8_arguments(len);
    // mpv wants a null after the last one.
    std::vector<const char *> arguments(len + 1);
    for (jsize i = 0; i < len; ++i) {
        jstring argument = static_cast<jstring>(env->GetObjectArrayElement(jarray, i));
        utf8_arguments[i] = get_utf8_string(env, argument);
        arguments[i] = utf8_arguments[i].c_str();
        env->DeleteLocalRef(argument);
    }

    return mpv_command_async(g_mpv, request_id, arguments.data());
}
