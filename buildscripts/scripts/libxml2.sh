#!/bin/bash -e

. ../../include/recipe.sh

# fontconfig reads its own small file with these, and nothing else uses the library.
build_with_meson -Dminimum=true -D{push,sax1}=enabled
