#!/bin/bash
set -e

. ./include/depinfo.sh

shopt -s nullglob # a project may have no patches
mkdir -p deps && cd deps

# Both of these fill a folder called "download" and rename it at the end, so a failed one isn't taken for done.

fetch_archive () { # folder, address
	[ -d "$1" ] && return
	rm -rf download
	mkdir download
	wget "$2" -O download.tar
	tar -xf download.tar -C download --strip-components=1
	rm download.tar
	mv download "$1"
}

fetch_git () { # folder, address, revision, options for git clone
	if [ ! -d "$1" ]; then
		rm -rf download
		git clone "${@:4}" "$2" download
		git -C download checkout "$3"
		git -C download submodule update --init --recursive
		mv download "$1"
	fi
	if [ "$(git -C "$1" rev-parse HEAD)" != "$(git -C "$1" rev-parse -q --verify "$3^{commit}")" ]; then
		echo >&2 "$1 does not match pinned revision $3. Use a clean dependency checkout."
		exit 1
	fi
}

# Applies patches/<folder>-*.patch, unless an earlier run already did.
apply_patches () { # folder
	local patch
	for patch in "$PWD/../patches/$1"-*.patch; do
		if git -C "$1" apply --check "$patch" 2>/dev/null; then
			git -C "$1" apply "$patch"
		elif ! git -C "$1" apply --reverse --check "$patch" 2>/dev/null; then
			echo >&2 "$(basename "$patch") does not match the dependency checkout:"
			git -C "$1" apply --check "$patch" || exit 1
		fi
	done
}

fetch_git dav1d https://github.com/videolan/dav1d "$v_dav1d"
fetch_git ffmpeg https://github.com/FFmpeg/FFmpeg "$v_ffmpeg" --depth=1 -b "$v_ffmpeg"
fetch_git freetype2 https://gitlab.freedesktop.org/freetype/freetype.git "VER-${v_freetype//./-}"
fetch_archive fribidi https://github.com/fribidi/fribidi/releases/download/v$v_fribidi/fribidi-$v_fribidi.tar.xz
fetch_archive harfbuzz https://github.com/harfbuzz/harfbuzz/releases/download/$v_harfbuzz/harfbuzz-$v_harfbuzz.tar.xz
fetch_archive unibreak https://github.com/adah1972/libunibreak/releases/download/libunibreak_${v_unibreak//./_}/libunibreak-$v_unibreak.tar.gz
fetch_archive libxml2 https://gitlab.gnome.org/GNOME/libxml2/-/archive/v$v_libxml2/libxml2-v$v_libxml2.tar.gz
fetch_archive fontconfig https://gitlab.freedesktop.org/fontconfig/fontconfig/-/archive/$v_fontconfig/fontconfig-$v_fontconfig.tar.gz
fetch_git libass "$libass_repository" "$v_libass"
fetch_git libplacebo https://github.com/haasn/libplacebo "$v_libplacebo"
fetch_git mpv https://github.com/mpv-player/mpv "$v_mpv"

apply_patches ffmpeg
apply_patches mpv
