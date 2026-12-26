#!/bin/bash -e

. ../../include/recipe.sh

build_with_meson -D{tests,docs}=false
