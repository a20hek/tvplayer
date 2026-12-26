#!/bin/bash -e

. ../../include/recipe.sh

mkdir -p $build
cd $build

../configure --host=$ndk_triple --with-pic --disable-shared

make -j$cores
make DESTDIR="$prefix_dir" install
