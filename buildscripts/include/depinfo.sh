#!/bin/bash -e

## Dependency versions
# Make sure to keep v_ndk and v_ndk_n in sync, both are listed on the NDK download page

v_sdk=16111833_latest
v_ndk=r30
v_ndk_n=30.0.16248370
v_sdk_platform=37.2
v_sdk_build_tools=37.0.0

v_unibreak=8.0.1
v_harfbuzz=15.2.0
v_fribidi=1.0.18
v_freetype=2.15.0
v_dav1d=1.5.5
v_libxml2=2.15.4
v_fontconfig=2.18.4
v_libass=1a25d26ea5d658aa73a7e3d4cda58b72fa87a5bc
libass_repository=https://github.com/Laskco/mpvNova-libass.git
v_ffmpeg=n9.1
v_libplacebo=ebdee6ac7d31db63ac622fbbbfcacda47ed31a65 # 7.420.0
# Pin upstream mpv; download-deps.sh applies the player patches.
v_mpv=489823608d22191fd51fea23521a37555f8963e1


## Dependency tree
# Projects without a line here need none of the others.

dep_ffmpeg=(dav1d)
dep_fontconfig=(libxml2 freetype2)
dep_libass=(freetype2 fontconfig fribidi harfbuzz unibreak)
dep_mpv=(ffmpeg libass libplacebo)
dep_mpvnova=(mpv)
