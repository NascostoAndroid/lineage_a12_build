#!/bin/bash
set -euo pipefail
WORK=${A12_WORK:-/work}
TREE=$WORK/lineage
CLANG=${A12_CLANG:-$TREE/prebuilts/clang/host/linux-x86/clang-r530567/bin/clang}
CRT=$TREE/out/soong/.intermediates/bionic/libc
SYSROOT=$TREE/out/soong/ndk/sysroot
"$CLANG" --target=aarch64-linux-android35 --sysroot="$SYSROOT" -nostdlib -fPIE -pie -Wall -Wextra -Werror \
 "$CRT/crtbegin_dynamic/android_arm64_armv8-a/crtbegin_dynamic.o" \
 "$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)/native-bokeh-probe.c" \
 -L"$SYSROOT/usr/lib/aarch64-linux-android/35" -lc -ldl \
 "$CRT/crtend_android/android_arm64_armv8-a/crtend_android.o" \
 -Wl,--dynamic-linker,/system/bin/linker64 -Wl,--no-undefined \
 -o "$WORK/out/camera-probe/native-bokeh-probe"
