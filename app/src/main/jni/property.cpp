#include <jni.h>
#include <stdlib.h>
#include <string>

#include <mpv/client.h>

#include "jni_utils.h"
#include "log.h"
#include "globals.h"

jni_func(jint, setOptionString, jstring joption, jstring jvalue) {
    CHECK_MPV_INIT();

    const std::string option = get_utf8_string(env, joption);
    const std::string value = get_utf8_string(env, jvalue);

    int result = mpv_set_option_string(g_mpv, option.c_str(), value.c_str());

    return result;
}

jni_func(jstring, getPropertyString, jstring jproperty) {
    CHECK_MPV_INIT();

    const std::string prop = get_utf8_string(env, jproperty);
    char *value;
    int result = mpv_get_property(g_mpv, prop.c_str(), MPV_FORMAT_STRING, &value);
    if (result == MPV_ERROR_PROPERTY_UNAVAILABLE)
        ALOGV("mpv_get_property(%s) was unavailable", prop.c_str());
    else if (result < 0)
        ALOGE("mpv_get_property(%s) returned error %s", prop.c_str(), mpv_error_string(result));
    if (result < 0)
        return NULL;

    jstring jvalue = new_utf8_string(env, value);
    mpv_free(value);
    return jvalue;
}

jni_func(void, setPropertyString, jstring jproperty, jstring jvalue) {
    CHECK_MPV_INIT();

    const std::string prop = get_utf8_string(env, jproperty);
    const std::string value = get_utf8_string(env, jvalue);
    int result = mpv_set_property_string(g_mpv, prop.c_str(), value.c_str());
    if (result < 0)
        ALOGE("mpv_set_property(%s) returned error %s", prop.c_str(), mpv_error_string(result));
}

jni_func(void, observeProperty, jstring property, jint format) {
    CHECK_MPV_INIT();
    const std::string prop = get_utf8_string(env, property);
    int result = mpv_observe_property(g_mpv, 0, prop.c_str(), (mpv_format)format);
    if (result < 0)
        ALOGE("mpv_observe_property(%s) format %d returned error %s", prop.c_str(), format, mpv_error_string(result));
}
