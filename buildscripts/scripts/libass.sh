#!/bin/bash -e

. ../../include/recipe.sh
. "$DIR/include/depinfo.sh"

if [ "$(git rev-parse HEAD)" != "$v_libass" ]; then
	echo >&2 "Refusing to build libass outside pinned revision $v_libass."
	exit 1
fi

# libass shares fontconfig's objects between threads, so fontconfig has to count its references with atomics.
if ! grep -qx '#define HAVE_STDATOMIC_PRIMITIVES 1' "$DIR/deps/fontconfig/$build/meson-config.h"; then
	echo >&2 "fontconfig was built without atomics."
	exit 1
fi
export CPPFLAGS="-DASS_EVENT_THREADS -DASS_FONTCONFIG_ATOMIC_REFS=1"

[ -f configure ] || ./autogen.sh

asm_args=--enable-asm
[[ "$ndk_triple" == "arm"* ]] && asm_args=

mkdir -p $build
cd $build

../configure \
	--host=$ndk_triple --with-pic $asm_args \
	--disable-shared \
	--enable-libunibreak --enable-fontconfig

make -j$cores
make DESTDIR="$prefix_dir" install
