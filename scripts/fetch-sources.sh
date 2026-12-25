#!/usr/bin/env bash
# Natív források letöltése rögzített verzióval és SHA-256 ellenőrzéssel.
# Cél: .tools/src/<név>. Már meglévő könyvtárat nem ír felül.
set -euo pipefail
ROOT=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)
SRC="$ROOT/.tools/src"
mkdir -p "$SRC"

fetch() { # név  url  sha256
  local name=$1 url=$2 sha=$3 tmp
  if [ -d "$SRC/$name" ]; then echo "[=] $name megvan"; return; fi
  tmp=$(mktemp)
  echo "[+] $name"
  curl -fsSL --retry 3 -o "$tmp" "$url"
  echo "$sha  $tmp" | sha256sum -c --quiet -
  mkdir -p "$SRC/$name"
  tar xf "$tmp" -C "$SRC/$name" --strip-components=1
  rm -f "$tmp"
}

fetch freerdp https://github.com/FreeRDP/FreeRDP/releases/download/3.35.0/freerdp-3.35.0.tar.gz \
  "$(cat "$ROOT/native/freerdp.sha256")"
fetch openssl https://github.com/openssl/openssl/releases/download/openssl-3.5.10/openssl-3.5.10.tar.gz \
  809c73022dfbda5dc7c6c6908cb838d59cbbace61c02f4e6b5cbf0b3c456ca03
fetch cjson https://github.com/DaveGamble/cJSON/archive/refs/tags/v1.7.19.tar.gz \
  7fa616e3046edfa7a28a32d5f9eacfd23f92900fe1f8ccd988c1662f30454562
fetch png https://github.com/pnggroup/libpng/archive/refs/tags/v1.6.58.tar.gz \
  a9d4df463d36a6e5f9c29bd6f4967312d17e996c1854f3511f833924eb1993cf
fetch jpeg https://github.com/libjpeg-turbo/libjpeg-turbo/releases/download/3.1.4.1/libjpeg-turbo-3.1.4.1.tar.gz \
  ecae8008e2cc9ade2f2c1bb9d5e6d4fb73e7c433866a056bd82980741571a022
fetch opus https://github.com/xiph/opus/releases/download/v1.5.2/opus-1.5.2.tar.gz \
  65c1d2f78b9f2fb20082c38cbe47c951ad5839345876e46941612ee87f9a7ce1
fetch uriparser https://github.com/uriparser/uriparser/releases/download/uriparser-1.0.2/uriparser-1.0.2.tar.xz \
  7b2496f9622b4b201186a3d159d278605f1fb7262402a10cc1c0824889798b00
fetch ffmpeg https://github.com/FFmpeg/FFmpeg/archive/refs/tags/n8.1.tar.gz \
  dd308201bb1239a1b73185f80c6b4121f4efdfa424a009ce544fd00bf736bb2e
# libvncserver: a 0.9.15 óta sok biztonsági javítás került a főágba, ezért rögzített commit (2026-12-22)
fetch vnc https://github.com/LibVNC/libvncserver/archive/54b537f5545eaf02534ebb285a9fbb9730a937b1.tar.gz \
  ee5ac062645520957e93ba9f09052f3242a0c52351b2d502030004a9d91b0f43

for p in "$ROOT"/native/patches/*.patch; do
  [ -e "$p" ] || continue
  lib=$(basename "$p" | cut -d- -f1)
  if git -C "$SRC/$lib" apply --check --unsafe-paths --directory="$SRC/$lib" "$p" 2>/dev/null; then
    git -C "$SRC/$lib" apply --unsafe-paths --directory="$SRC/$lib" "$p" && echo "[patch] $(basename "$p")"
  else
    echo "[=] $(basename "$p") már alkalmazva (vagy nem illeszkedik)"
  fi
done
