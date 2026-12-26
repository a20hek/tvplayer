#!/bin/bash -e

. ../../include/recipe.sh

build_with_meson -Denable_tests=false -Db_lto=true -Dstack_alignment=16
