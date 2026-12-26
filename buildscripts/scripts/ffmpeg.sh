#!/bin/bash -e

. ../../include/recipe.sh

mkdir -p $build
cd $build

cpu=armv7-a
[[ "$ndk_triple" == "aarch64"* ]] && cpu=armv8-a

cpuflags=
[[ "$ndk_triple" == "arm"* ]] && cpuflags="$cpuflags -mfpu=neon -mcpu=cortex-a8"

args=(
	--target-os=android
	--cross-prefix=$ndk_triple- --cc=$CC --pkg-config=pkg-config --nm=llvm-nm
	--arch=${ndk_triple%%-*} --cpu=$cpu
	--extra-cflags="-I$prefix_dir/include $cpuflags" --extra-ldflags="-L$prefix_dir/lib"

	--enable-{jni,mediacodec,libdav1d} --disable-vulkan
	--disable-static --enable-shared --enable-{gpl,version3}

	--disable-{stripping,doc,programs}
	# to keep the build lean we disable some feature quite aggressively:
	# - muxers, encoders: the Android app does not have any way to use these
	# - avdevice: no practical use on Android
	--disable-{muxers,encoders,avdevice}
	# required by mpv's ad_spdif passthrough decoder (AC3/EAC3/DTS/TrueHD)
	--enable-muxer=spdif
)
../configure "${args[@]}"

make -j$cores
make DESTDIR="$prefix_dir" install
