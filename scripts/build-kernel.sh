#!/usr/bin/env bash
# Compila um kernel do projeto fora da arvore de codigo (O=), com o toolchain da Samsung (clang r383902).
# Nao grava nada no aparelho: so gera arquivos em $OUT.
#
# Uso:
#   scripts/build-kernel.sh [diretorio_do_kernel] [defconfig]
# Padroes:
#   diretorio_do_kernel = $A12_WORK/lineage/kernel/samsung/mt6765
#   defconfig           = a12_defconfig
# Variaveis opcionais: A12_WORK, CLANG_DIR, OUT, JOBS
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
WORK="${A12_WORK:-$HOME/a12-work}"
KDIR="${1:-$WORK/lineage/kernel/samsung/mt6765}"
DEFCONFIG="${2:-a12_defconfig}"
OUT="${OUT:-$WORK/out/kernel-$(basename "$KDIR")-${DEFCONFIG%_defconfig}}"
JOBS="${JOBS:-$(nproc)}"

# clang r383902 (Android 11), o mesmo indicado no README_Kernel.txt da Samsung
CLANG_URL="https://android.googlesource.com/platform/prebuilts/clang/host/linux-x86/+archive/refs/heads/android11-release/clang-r383902.tar.gz"
CLANG_SHA256="1651944c99b12ef64b968f7261463236409d94a0429434aad416c00e27276faa"
CLANG_DIR="${CLANG_DIR:-$WORK/toolchains/clang-r383902}"
LLVM_CROSS_DIR="${LLVM_CROSS_DIR:-$WORK/toolchains/llvm-cross}"

if [[ ! -x "$CLANG_DIR/bin/clang" ]]; then
  echo ">> baixando clang r383902 de android.googlesource.com"
  mkdir -p "$CLANG_DIR"
  tmp=$(mktemp)
  curl -fsSL "$CLANG_URL" -o "$tmp"
  echo "$CLANG_SHA256  $tmp" | sha256sum -c -
  tar -xzf "$tmp" -C "$CLANG_DIR"
  rm -f "$tmp"
fi
"$CLANG_DIR/bin/clang" --version | head -1

# Linux 4.19's clang integration derives the target triple from CROSS_COMPILE. Provide
# GNU-prefixed wrappers backed by the pinned LLVM binutils so no host cross-binutils package
# is required.
mkdir -p "$LLVM_CROSS_DIR"
for tool in ar nm objcopy objdump readelf ranlib size strip; do
  [[ -e "$LLVM_CROSS_DIR/llvm-$tool" ]] || ln -s "$CLANG_DIR/bin/llvm-$tool" "$LLVM_CROSS_DIR/llvm-$tool"
  [[ -e "$LLVM_CROSS_DIR/aarch64-linux-gnu-$tool" ]] || ln -s "$CLANG_DIR/bin/llvm-$tool" "$LLVM_CROSS_DIR/aarch64-linux-gnu-$tool"
  [[ -e "$LLVM_CROSS_DIR/arm-linux-gnueabi-$tool" ]] || ln -s "$CLANG_DIR/bin/llvm-$tool" "$LLVM_CROSS_DIR/arm-linux-gnueabi-$tool"
done

[[ -f "$KDIR/Makefile" ]] || { echo "Kernel nao encontrado em $KDIR" >&2; exit 1; }
[[ -f "$KDIR/arch/arm64/configs/$DEFCONFIG" ]] || { echo "Defconfig $DEFCONFIG nao existe" >&2; exit 1; }

# Patches do projeto para este kernel (patches/<nome_do_diretorio>/*.patch), aplicados num worktree limpo
PATCH_DIR="$ROOT/patches/$(basename "$KDIR")"
if compgen -G "$PATCH_DIR/*.patch" > /dev/null; then
  echo ">> aplicando patches de $PATCH_DIR"
  git -C "$KDIR" diff --quiet || { echo "Worktree do kernel nao esta limpo" >&2; exit 1; }
  for patch in "$PATCH_DIR"/*.patch; do
    subject=$(git mailinfo /dev/null /dev/null < "$patch" | sed -n 's/^Subject: //p')
    log=$(git -C "$KDIR" log --format=%s -n 100)  # sem pipe: grep -q + pipefail daria SIGPIPE
    if grep -qxF "$subject" <<< "$log"; then
      echo "   ja aplicado: $subject"
    else
      git -C "$KDIR" -c user.name="GalaxyA12-LineageOS" -c user.email="a12-build@localhost" am --3way "$patch"
    fi
  done
fi

mkdir -p "$OUT"
MAKE_ARGS=(
  -C "$KDIR" O="$OUT" ARCH=arm64
  CC="$CLANG_DIR/bin/clang"
  LD="$CLANG_DIR/bin/ld.lld"   # o kernel do aparelho foi linkado com LLD 11.0.1 (ver /proc/version)
  CLANG_TRIPLE=aarch64-linux-gnu-
  CROSS_COMPILE="$LLVM_CROSS_DIR/aarch64-linux-gnu-"
  CROSS_COMPILE_ARM32="$LLVM_CROSS_DIR/arm-linux-gnueabi-"
  KCFLAGS=-w CONFIG_SECTION_MISMATCH_WARN_ONLY=y
)
export ANDROID_MAJOR_VERSION=r PLATFORM_VERSION=12

echo ">> $DEFCONFIG em $KDIR -> $OUT"
make "${MAKE_ARGS[@]}" "$DEFCONFIG"
# The A12 does not use in-kernel module signatures. Avoid building extract-cert when the
# host does not ship OpenSSL development headers; this does not change the device ABI.
if [[ "${DISABLE_SYSTEM_TRUSTED_KEYRING:-1}" == 1 ]]; then
  sed -i 's/^CONFIG_SYSTEM_TRUSTED_KEYRING=y/# CONFIG_SYSTEM_TRUSTED_KEYRING is not set/' "$OUT/.config"
  sed -i '/^CONFIG_SYSTEM_TRUSTED_KEYS=/d' "$OUT/.config"
  make "${MAKE_ARGS[@]}" olddefconfig >/dev/null
fi
make "${MAKE_ARGS[@]}" -j"$JOBS" 2>&1 | tee "$OUT/build.log"

echo ">> artefatos"
for f in "$OUT"/arch/arm64/boot/Image*; do [[ -e "$f" ]] && ls -l "$f"; done
find "$OUT/arch/arm64/boot/dts" -name '*.dtb*' -newer "$OUT/.config" 2>/dev/null | head -20
