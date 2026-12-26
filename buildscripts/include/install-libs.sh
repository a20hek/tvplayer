#!/bin/bash
# Puts rebuilt libraries, <folder>/<abi>/*.so, in the app and records their hashes. Run it in the project's folder.
set -e

for player in "$1"/*/libplayer.so; do
	abi=$(basename "$(dirname "$player")")
	# The filename parser isn't among them: build-anitomy.ps1 builds it.
	find "app/src/main/jniLibs/$abi" -name '*.so' ! -name libmpvnova_anitomy.so -delete
	install -m 644 "$1/$abi"/*.so "app/src/main/jniLibs/$abi/"
done
shasum -a 256 app/src/main/jniLibs/*/*.so > gradle/native-libraries.sha256
