LOCAL_PATH:= $(call my-dir)

ifeq ($(TARGET_ARCH_ABI),armeabi-v7a)
PREFIX = $(PREFIX32)
endif
ifeq ($(TARGET_ARCH_ABI),arm64-v8a)
PREFIX = $(PREFIX64)
endif

define MY_PREBUILT
include $$(CLEAR_VARS)
LOCAL_MODULE := $(1)
LOCAL_SRC_FILES := $$(PREFIX)/lib/$(1).so
LOCAL_EXPORT_C_INCLUDES := $$(PREFIX)/include
include $$(PREBUILT_SHARED_LIBRARY)
endef

# ndk-build copies each of these, stripped, next to libplayer.so.
$(foreach lib,libswresample libavutil libavcodec libavformat libswscale \
	libavfilter libmpv,$(eval $(call MY_PREBUILT,$(lib))))

include $(CLEAR_VARS)

LOCAL_MODULE    := libplayer
LOCAL_CFLAGS    := -Werror
LOCAL_CPPFLAGS  += -std=c++11
LOCAL_LDFLAGS   += -Wl,-z,max-page-size=16384 -Wl,-z,common-page-size=16384
LOCAL_SRC_FILES := \
	main.cpp \
	render.cpp \
	log.cpp \
	jni_utils.cpp \
	property.cpp \
	event.cpp
LOCAL_LDLIBS    := -llog -ldl
LOCAL_SHARED_LIBRARIES := avcodec mpv

include $(BUILD_SHARED_LIBRARY)
