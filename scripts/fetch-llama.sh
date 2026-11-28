#!/usr/bin/env bash
# Clona llama.cpp en la versión fijada, dentro de app/src/main/cpp/llama.cpp.
set -euo pipefail
TAG="${LLAMA_CPP_TAG:-b12833}"
DEST="$(dirname "$0")/../app/src/main/cpp/llama.cpp"
if [ -d "$DEST/.git" ] || [ -f "$DEST/CMakeLists.txt" ]; then
  echo "llama.cpp ya está en $DEST"
  exit 0
fi
git clone --depth 1 --branch "$TAG" https://github.com/ggml-org/llama.cpp "$DEST"
