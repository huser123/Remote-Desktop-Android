#!/usr/bin/env bash
# Natív könyvtárak keresztfordítása Androidra.
#   scripts/build-native.sh arm64-v8a            minden lépés
#   scripts/build-native.sh x86_64 freerdp jni   csak a megadott lépések
# Környezet: ANDROID_NDK (alap: .tools/sdk/ndk/<legújabb>), JOBS (alap: 4)
set -euo pipefail
ROOT=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)
ABI=${1:?ABI kell: arm64-v8a vagy x86_64}; shift
STEPS=("$@"); [ ${#STEPS[@]} -gt 0 ] || STEPS=(openssl cjson png jpeg opus uriparser ffmpeg freerdp vnc jni)
API=29
JOBS=${JOBS:-4}
SDK=${ANDROID_HOME:-$ROOT/.tools/sdk}
NDK=${ANDROID_NDK:-$(ls -d "$SDK"/ndk/* | sort -V | tail -1)}
CMAKE_DIR=$(ls -d "$SDK"/cmake/* | sort -V | tail -1)/bin
TC="$NDK/toolchains/llvm/prebuilt/linux-x86_64"
SRC="$ROOT/.tools/src"; BLD="$ROOT/.tools/build/$ABI"; OUT="$ROOT/.tools/out/$ABI"
mkdir -p "$BLD" "$OUT/lib/pkgconfig" "$OUT/include"
# OpenSSL Configure perl-moduljai (ha a rendszerben nincsenek)
if [ -d "$ROOT/.tools/host/perl" ]; then
  P="$ROOT/.tools/host/perl/usr"
  export PERL5LIB="$P/share/perl5/vendor_perl:$P/share/perl5:$P/lib64/perl5/vendor_perl:$P/lib64/perl5"
fi
export PKG_CONFIG_LIBDIR="$OUT/lib/pkgconfig" PKG_CONFIG_PATH=

case $ABI in
  arm64-v8a) OSSL=android-arm64; FFARCH=aarch64; TRIPLE=aarch64-linux-android; FFEXTRA=(--cpu=armv8-a --enable-neon);;
  x86_64)    OSSL=android-x86_64; FFARCH=x86_64; TRIPLE=x86_64-linux-android; FFEXTRA=(--disable-x86asm);;
  *) echo "Nem támogatott ABI: $ABI" >&2; exit 2;;
esac

cm() { # név forrás cmake-opciók...
  local name=$1 src=$2; shift 2
  "$CMAKE_DIR/cmake" -S "$src" -B "$BLD/$name" -G Ninja \
    -DCMAKE_MAKE_PROGRAM="$CMAKE_DIR/ninja" \
    -DCMAKE_TOOLCHAIN_FILE="$NDK/build/cmake/android.toolchain.cmake" \
    -DANDROID_ABI="$ABI" -DANDROID_PLATFORM=android-$API -DANDROID_STL=c++_static \
    -DCMAKE_BUILD_TYPE=Release -DCMAKE_POLICY_VERSION_MINIMUM=3.5 \
    -DCMAKE_POSITION_INDEPENDENT_CODE=ON \
    -DCMAKE_FIND_ROOT_PATH="$OUT" -DCMAKE_PREFIX_PATH="$OUT" \
    -DCMAKE_FIND_ROOT_PATH_MODE_PACKAGE=BOTH \
    -DCMAKE_INSTALL_PREFIX="$OUT" -DCMAKE_INSTALL_LIBDIR=lib -DCMAKE_INSTALL_INCLUDEDIR=include \
    "$@"
}
inst() { "$CMAKE_DIR/ninja" -C "$BLD/$1" -j"$JOBS" install; }

# no-module: a "legacy" szolgáltató (a VNC-jelszóhoz kellő DES) a libcryptóba épül, nem külön betöltendő fájl
b_openssl() {
  mkdir -p "$BLD/openssl"; cd "$BLD/openssl"
  export ANDROID_NDK_ROOT="$NDK"
  PATH="$TC/bin:$PATH" perl "$SRC/openssl/Configure" $OSSL shared no-module no-tests no-apps no-docs no-engine \
    -U__ANDROID_API__ -D__ANDROID_API__=$API -Wl,-z,max-page-size=16384 \
    --prefix="$OUT" --libdir=lib --openssldir=/system/etc/security
  PATH="$TC/bin:$PATH" make -j"$JOBS" SHLIB_EXT=.so build_libs
  PATH="$TC/bin:$PATH" make SHLIB_EXT=.so install_dev
}
b_cjson()     { cm cjson "$SRC/cjson" -DBUILD_SHARED_LIBS=OFF -DENABLE_CJSON_TEST=OFF -DENABLE_HIDDEN_SYMBOLS=OFF; inst cjson; }
b_png()       { cm png "$SRC/png" -DPNG_SHARED=OFF -DPNG_STATIC=ON -DPNG_TESTS=OFF -DPNG_TOOLS=OFF; inst png; }
b_jpeg()      { local simd=ON; [ "$ABI" = x86_64 ] && simd=OFF
                cm jpeg "$SRC/jpeg" -DENABLE_SHARED=OFF -DENABLE_STATIC=ON -DWITH_TURBOJPEG=ON -DWITH_SIMD=$simd -DWITH_TOOLS=OFF -DWITH_TESTS=OFF; inst jpeg; }
b_opus()      { cm opus "$SRC/opus" -DBUILD_SHARED_LIBS=OFF -DOPUS_BUILD_TESTING=OFF -DOPUS_BUILD_PROGRAMS=OFF; inst opus; }
b_uriparser() { cm uriparser "$SRC/uriparser" -DBUILD_SHARED_LIBS=OFF -DURIPARSER_BUILD_DOCS=OFF -DURIPARSER_BUILD_TESTS=OFF -DURIPARSER_BUILD_TOOLS=OFF; inst uriparser; }

# FFmpeg: csak az RDP-hez kellő kodekek, LGPL-konfiguráció (nincs --enable-gpl / nonfree)
b_ffmpeg() {
  mkdir -p "$BLD/ffmpeg"; cd "$BLD/ffmpeg"
  "$SRC/ffmpeg/configure" --prefix="$OUT" --libdir="$OUT/lib" \
    --cross-prefix="$TC/bin/llvm-" --cc="$TC/bin/${TRIPLE}${API}-clang" --cxx="$TC/bin/${TRIPLE}${API}-clang++" \
    --sysroot="$TC/sysroot" --arch=$FFARCH --target-os=android --enable-cross-compile --enable-pic \
    --extra-ldflags="-Wl,-z,max-page-size=16384" "${FFEXTRA[@]}" \
    --enable-shared --disable-static --disable-programs --disable-doc --disable-debug \
    --disable-avdevice --disable-avformat --disable-avfilter --disable-network \
    --disable-everything \
    --enable-decoder=h264,aac,mp3,adpcm_ms,adpcm_ima_wav,gsm_ms,pcm_alaw,pcm_mulaw,pcm_s16le,pcm_u8 \
    --enable-encoder=aac,adpcm_ms,adpcm_ima_wav,pcm_alaw,pcm_mulaw,pcm_s16le,pcm_u8 \
    --enable-parser=h264,aac,mpegaudio
  make -j"$JOBS"
  make install
}

b_freerdp() {
  cm freerdp "$SRC/freerdp" -DBUILD_SHARED_LIBS=ON -DOPENSSL_ROOT_DIR="$OUT" \
    -DPKG_CONFIG_EXECUTABLE="$(command -v pkg-config)" -DFREERDP_UNIFIED_BUILD=ON \
    -DWITHOUT_WINPR_3x_DEPRECATED=ON -DWITHOUT_FREERDP_3x_DEPRECATED=ON \
    -DWITH_CLIENT_SDL=OFF -DWITH_SAMPLE=OFF -DWITH_SERVER=OFF -DWITH_MANPAGES=OFF -DWITH_SYSTEMD=OFF \
    -DWITH_CCACHE=OFF -DWITH_CLANG_FORMAT=OFF -DBUILD_TESTING=OFF \
    -DWITH_INTERNAL_RC4=ON -DWITH_INTERNAL_MD4=ON -DWITH_INTERNAL_MD5=ON -DWITH_OPENSSL=ON \
    -DWITH_MEDIACODEC=ON -DWITH_FFMPEG=ON -DWITH_SWSCALE=ON -DWITH_OPENH264=OFF \
    -DWINPR_UTILS_IMAGE_PNG=ON -DWINPR_UTILS_IMAGE_WEBP=OFF -DWINPR_UTILS_IMAGE_JPEG=ON -DCMAKE_DISABLE_FIND_PACKAGE_libjpeg-turbo=ON \
    -DWITH_OPUS=ON -DWITH_CJSON_REQUIRED=ON -DWITH_VERBOSE_WINPR_ASSERT=OFF \
    -DCHANNEL_PRINTER_CLIENT=ON -DCHANNEL_RDPECAM_CLIENT=OFF -DCHANNEL_TELEMETRY=OFF \
    -DCHANNEL_URBDRC=OFF -DCHANNEL_SMARTCARD=OFF -DCHANNEL_TSMF=OFF
  inst freerdp
}

b_vnc() {
  cm vnc "$SRC/vnc" -DBUILD_SHARED_LIBS=OFF -DWITH_LIBVNCSERVER=OFF -DWITH_LIBVNCCLIENT=ON \
    -DWITH_EXAMPLES=OFF -DWITH_TESTS=OFF -DWITH_SDL=OFF -DWITH_GTK=OFF -DWITH_QT=OFF -DWITH_XCB=OFF \
    -DWITH_GNUTLS=OFF -DWITH_GCRYPT=OFF -DWITH_OPENSSL=ON -DOPENSSL_ROOT_DIR="$OUT" \
    -DWITH_FFMPEG=OFF -DWITH_LIBSSHTUNNEL=OFF -DWITH_SASL=OFF -DWITH_SYSTEMD=OFF
  inst vnc
}

b_jni() {
  cm jni "$ROOT/native" -DDEPS="$OUT" -DFREERDP_SRC="$SRC/freerdp" -DVNC_SRC="$SRC/vnc"
  "$CMAKE_DIR/ninja" -C "$BLD/jni" -j"$JOBS"
  local dst="$ROOT/app/src/main/jniLibs/$ABI" l
  rm -rf "$dst"; mkdir -p "$dst"
  cp "$BLD/jni/libfreerdp-android.so" "$BLD/jni/libtavasztal-vnc.so" "$dst/"
  for l in crypto ssl avcodec avutil swscale swresample freerdp3 freerdp-client3 winpr3; do cp -L "$OUT/lib/lib$l.so" "$dst/"; done
  "$TC/bin/llvm-strip" --strip-unneeded "$dst"/*.so
  du -ch "$dst"/*.so | tail -1
}

for s in "${STEPS[@]}"; do echo "=== $ABI: $s"; ( set -e; b_"$s" ); done
