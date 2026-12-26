#!/bin/bash

DIR="$( cd "$( dirname "${BASH_SOURCE[0]}" )/.." && pwd )"

os=linux
[[ "$OSTYPE" == "darwin"* ]] && os=mac

[ -z "$cores" ] && cores=$(getconf _NPROCESSORS_ONLN)

if [ "$os" == "mac" ]; then
	# various things rely on GNU behaviour
	export INSTALL=`which ginstall`
	export SED=gsed
fi

unset ANDROID_SDK_ROOT
export ANDROID_HOME="$DIR/sdk/android-sdk-$os"
# for all other NDK/compiler-related variables see buildall.sh
