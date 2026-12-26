#!/bin/bash
# The start of every recipe that builds in deps/<name>. Sets $build and handles `clean`.

. ../../include/path.sh

build=_build$ndk_suffix

if [ "$1" == "clean" ]; then
	rm -rf $build
	exit 0
fi

# Builds and installs a project that uses Meson. Takes its options.
build_with_meson () {
	unset CC CXX # meson wants these unset

	meson setup $build --cross-file "$prefix_dir"/crossfile.txt "$@"

	ninja -C $build -j$cores
	DESTDIR="$prefix_dir" ninja -C $build install
}
