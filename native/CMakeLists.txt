# TávAsztal natív JNI-rétege: a FreeRDP saját Android JNI-je + a VNC-híd.
cmake_minimum_required(VERSION 3.22)
project(tavasztal C)
set(CMAKE_C_STANDARD 11)
if(NOT DEPS OR NOT FREERDP_SRC)
  message(FATAL_ERROR "A scripts/build-native.sh hívja (DEPS, FREERDP_SRC).")
endif()
add_link_options(-Wl,-z,max-page-size=16384)

set(FJ "${FREERDP_SRC}/client/Android/Studio/freeRDPCore/src/main/cpp")
add_library(freerdp-android SHARED
  ${FJ}/android_cliprdr.c ${FJ}/android_disp.c ${FJ}/android_event.c ${FJ}/android_freerdp.c
  ${FJ}/android_jni_utils.c ${FJ}/android_jni_callback.c ${FJ}/android_rail.c
  jni/rdp_ext.c)
target_include_directories(freerdp-android PRIVATE ${FJ} "${DEPS}/include/freerdp3" "${DEPS}/include/winpr3")
target_link_libraries(freerdp-android PRIVATE
  "${DEPS}/lib/libfreerdp-client3.so" "${DEPS}/lib/libfreerdp3.so" "${DEPS}/lib/libwinpr3.so" log dl jnigraphics)

add_library(tavasztal-vnc SHARED jni/vnc_jni.c)
target_include_directories(tavasztal-vnc PRIVATE "${DEPS}/include")
target_compile_options(tavasztal-vnc PRIVATE -Wall -Wextra -Wno-unused-parameter -fvisibility=hidden)
target_link_libraries(tavasztal-vnc PRIVATE
  "${DEPS}/lib/libvncclient.a" "${DEPS}/lib/libturbojpeg.a" "${DEPS}/lib/libssl.so" "${DEPS}/lib/libcrypto.so" z m log jnigraphics)
