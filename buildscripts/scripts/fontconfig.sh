#!/bin/bash -e

. ../../include/recipe.sh

build_with_meson -D{tests,doc,tools,nls}=disabled -Dxml-backend=libxml2
