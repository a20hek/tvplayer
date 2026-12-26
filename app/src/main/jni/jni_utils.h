#pragma once

#include <jni.h>
#include <string>

// Native entrypoints live on app.mpvnova.player.MPVLib.
#define jni_func_name(name) Java_app_mpvnova_player_MPVLib_##name
#define jni_func(return_type, name, ...) extern "C" JNIEXPORT return_type JNICALL jni_func_name(name) (JNIEnv *env, jobject obj, ##__VA_ARGS__)

void init_methods_cache(JNIEnv *env);
jstring new_utf8_string(JNIEnv *env, const char *value);
std::string get_utf8_string(JNIEnv *env, jstring value);

#ifndef UTIL_EXTERN
#define UTIL_EXTERN extern
#endif

UTIL_EXTERN jclass mpv_MPVLib;
UTIL_EXTERN jmethodID mpv_MPVLib_eventProperty_S,
	mpv_MPVLib_eventProperty_Sb,
	mpv_MPVLib_eventProperty_Sl,
	mpv_MPVLib_eventProperty_Sd,
	mpv_MPVLib_eventProperty_SS,
	mpv_MPVLib_event,
	mpv_MPVLib_stringFromUtf8,
	mpv_MPVLib_bytesFromString;
