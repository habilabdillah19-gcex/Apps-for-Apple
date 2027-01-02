#!/bin/sh
# Rebuilds the 3D assets. MATC must be the matc of the Filament version in app/build.gradle (1.75.0).
set -e
cd "$(dirname "$0")"
OUT=../../app/src/main/assets/ar3d
mkdir -p "$OUT"
for m in solid light glow; do "${MATC:?path to matc}" -p mobile -a opengl -O -o "$OUT/$m.filamat" "$m.mat"; done
node bake.js
