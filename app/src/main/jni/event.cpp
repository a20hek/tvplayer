#include <jni.h>
#include <string>

#include <mpv/client.h>

#include "globals.h"
#include "jni_utils.h"
#include "log.h"

static void sendPropertyUpdateToJava(JNIEnv *env, mpv_event_property *prop)
{
    jstring jprop = env->NewStringUTF(prop->name);
    jstring jvalue = NULL;
    switch (prop->format) {
    case MPV_FORMAT_NONE:
        env->CallStaticVoidMethod(mpv_MPVLib, mpv_MPVLib_eventProperty_S, jprop);
        break;
    case MPV_FORMAT_FLAG:
        env->CallStaticVoidMethod(mpv_MPVLib, mpv_MPVLib_eventProperty_Sb, jprop,
            (jboolean) (*(int*)prop->data != 0));
        break;
    case MPV_FORMAT_INT64:
        env->CallStaticVoidMethod(mpv_MPVLib, mpv_MPVLib_eventProperty_Sl, jprop,
            (jlong) *(int64_t*)prop->data);
        break;
    case MPV_FORMAT_DOUBLE:
        env->CallStaticVoidMethod(mpv_MPVLib, mpv_MPVLib_eventProperty_Sd, jprop,
            (jdouble) *(double*)prop->data);
        break;
    case MPV_FORMAT_STRING:
        jvalue = new_utf8_string(env, *(const char**)prop->data);
        env->CallStaticVoidMethod(mpv_MPVLib, mpv_MPVLib_eventProperty_SS, jprop, jvalue);
        break;
    default:
        ALOGV("sendPropertyUpdateToJava: Unknown property update format received in callback: %d!", prop->format);
        break;
    }
    env->DeleteLocalRef(jprop);
    env->DeleteLocalRef(jvalue);
}

void *event_thread(void *arg)
{
    JNIEnv *env = NULL;
    if (g_vm->AttachCurrentThread(&env, NULL) != JNI_OK)
        die("failed to acquire java env");

    while (1) {
        mpv_event *mp_event;
        mpv_event_property *mp_property = NULL;
        mpv_event_log_message *msg = NULL;

        mp_event = mpv_wait_event(g_mpv, -1.0);

        if (g_event_thread_request_exit)
            break;

        if (mp_event->event_id == MPV_EVENT_NONE)
            continue;

        switch (mp_event->event_id) {
        case MPV_EVENT_LOG_MESSAGE:
            msg = (mpv_event_log_message*)mp_event->data;
            ALOGV("[%s:%s] %s", msg->prefix, msg->level, msg->text);
            break;
        case MPV_EVENT_PROPERTY_CHANGE:
            mp_property = (mpv_event_property*)mp_event->data;
            sendPropertyUpdateToJava(env, mp_property);
            break;
        case MPV_EVENT_COMMAND_REPLY: {
            const std::string name = "command-result/" + std::to_string(mp_event->reply_userdata);
            int64_t status = mp_event->error;
            mpv_event_property result = {name.c_str(), MPV_FORMAT_INT64, &status};
            sendPropertyUpdateToJava(env, &result);
            break;
        }
        case MPV_EVENT_HOOK: {
            const auto *hook = static_cast<mpv_event_hook*>(mp_event->data);
            const std::string name = std::string("hook/") + hook->name;
            int64_t hook_id = static_cast<int64_t>(hook->id);
            mpv_event_property prop = {name.c_str(), MPV_FORMAT_INT64, &hook_id};
            sendPropertyUpdateToJava(env, &prop);
            if (env->ExceptionCheck()) {
                ALOGE("Unhandled exception in hook %s", hook->name);
                env->ExceptionClear();
            }
            mpv_hook_continue(g_mpv, hook->id);
            break;
        }
        default:
            if (mp_event->event_id == MPV_EVENT_END_FILE) {
                const auto *end = static_cast<mpv_event_end_file*>(mp_event->data);
                int64_t reason = end->reason;
                mpv_event_property reason_property = {
                    "end-file-reason", MPV_FORMAT_INT64, &reason
                };
                sendPropertyUpdateToJava(env, &reason_property);
            }
            ALOGV("event: %s\n", mpv_event_name(mp_event->event_id));
            env->CallStaticVoidMethod(mpv_MPVLib, mpv_MPVLib_event, (jint) mp_event->event_id);
            break;
        }
    }

    g_vm->DetachCurrentThread();

    return NULL;
}
