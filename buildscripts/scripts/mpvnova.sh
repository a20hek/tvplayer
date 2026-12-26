#!/bin/bash -e

. ./buildscripts/include/path.sh

if [ "$1" == "clean" ]; then
	rm -rf {app,.}/build app/src/main/{libs,obj}
	exit 0
fi

nativeprefix () {
	if [ -f "$DIR/prefix/$1/lib/libmpv.so" ]; then
		echo "$DIR/prefix/$1"
	else
		echo >&2 "Warning: libmpv.so not found in native prefix for $1, the app keeps the libraries it has"
	fi
}

prefix32=$(nativeprefix "armv7l")
prefix64=$(nativeprefix "arm64")

if [[ -z "$prefix32" && -z "$prefix64" ]]; then
	echo >&2 "Error: no mpv library detected."
	exit 1
fi

PREFIX32="$prefix32" PREFIX64="$prefix64" ndk-build -C app/src/main -j"$cores"
# Gradle packages jniLibs, not the libs folder ndk-build writes to.
"$DIR/include/install-libs.sh" app/src/main/libs

./gradlew assembleDebug assembleRelease
