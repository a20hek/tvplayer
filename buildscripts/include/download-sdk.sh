#!/bin/bash
set -e

. ./include/depinfo.sh

. ./include/path.sh # load $os var

if [ "$os" == "linux" ]; then
	if hash yum &>/dev/null; then
		sudo yum install autoconf pkgconfig libtool ninja-build \
			unzip wget meson gperf
	elif apt-get -v &>/dev/null; then
		sudo apt-get install autoconf pkg-config libtool ninja-build \
			unzip wget meson gperf
	else
		echo "Note: dependencies were not installed, you have to do that manually."
	fi

	if ! javac -version &>/dev/null; then
		echo "Error: missing Java Development Kit."
		hash yum &>/dev/null && \
			echo "Install it using e.g. sudo yum install java-latest-openjdk-devel"
		apt-get -v &>/dev/null && \
			echo "Install it using e.g. sudo apt-get install default-jdk-headless"
		exit 255
	fi
elif [ "$os" == "mac" ]; then
	if ! hash brew 2>/dev/null; then
		echo "Error: brew not found. You need to install Homebrew: https://brew.sh/"
		exit 255
	fi
	brew install \
		automake autoconf libtool pkg-config \
		coreutils gnu-sed wget meson ninja gperf
	if ! javac -version &>/dev/null; then
		echo "Error: missing Java Development Kit. Install it manually."
		exit 255
	fi
fi

mkdir -p sdk && cd sdk

if [ ! -d "android-sdk-${os}" ]; then
	echo "Android SDK not found. Downloading commandline tools."
	# Renamed at the end, so a failed download isn't taken for done.
	rm -rf download
	wget "https://dl.google.com/android/repository/commandlinetools-${os}-${v_sdk}.zip" -O download.zip
	unzip -q -d download download.zip
	rm download.zip
	mv download "android-sdk-${os}"
fi
sdkmanager () {
	local exe="./android-sdk-$os/cmdline-tools/latest/bin/sdkmanager"
	[ -x "$exe" ] || exe="./android-sdk-$os/cmdline-tools/bin/sdkmanager"
	"$exe" --sdk_root="${ANDROID_HOME}" "$@"
}
echo y | sdkmanager \
	"platforms;android-${v_sdk_platform}" "build-tools;${v_sdk_build_tools}"

# Android NDK (either standalone or installed by SDK)
if [ ! -d "android-ndk-${v_ndk}" ]; then
	echo y | sdkmanager "ndk;${v_ndk_n}"
	ln -s "android-sdk-$os/ndk/${v_ndk_n}" "android-ndk-${v_ndk}"
fi
if ! grep -qF "${v_ndk_n}" "android-ndk-${v_ndk}/source.properties"; then
	echo "Error: NDK exists but is not the correct version (expecting ${v_ndk_n})"
	exit 255
fi
