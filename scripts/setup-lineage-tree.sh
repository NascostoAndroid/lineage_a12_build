#!/usr/bin/env bash
# Prepara a arvore do LineageOS 22.2 para o Galaxy A12:
#   1. repo init/sync com o manifest local fixado (manifests/local_manifests/a12.xml)
#   2. copia device/samsung/a12 do projeto e o kernel do A12 (kernel/samsung/mt6765)
#   3. copia kernel, dtb e dtbo pre-compilados para device/samsung/a12-prebuilt
#
# Uso: scripts/setup-lineage-tree.sh [--no-sync]
# Requer: scripts/import-samsung-oss.sh, scripts/build-kernel.sh e scripts/build-dtbo.sh ja executados.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
WORK="${A12_WORK:-$HOME/a12-work}"
TREE="${LINEAGE_TREE:-$WORK/lineage}"
KSRC="${KSRC:-$TREE/kernel/samsung/mt6765}"
KOUT="${KOUT:-$WORK/out/kernel-mt6765-a12}"
BRANCH=lineage-22.2

# repo init creates local manifest commits and requires a Git identity even
# when the build itself never commits source changes.
git config --global user.name "${A12_GIT_NAME:-Nascosto}"
git config --global user.email "${A12_GIT_EMAIL:-nascosto-dev@users.noreply.github.com}"

mkdir -p "$TREE"
cd "$TREE"
if [[ ! -d .repo ]]; then
  repo init -u https://github.com/LineageOS/android.git -b "$BRANCH" --git-lfs --depth=1 --no-clone-bundle
fi
mkdir -p .repo/local_manifests
cp "$ROOT"/manifests/local_manifests/*.xml .repo/local_manifests/

if [[ "${1:-}" != "--no-sync" ]]; then
  repo sync -c -j"${SYNC_JOBS:-12}" --no-tags --no-clone-bundle --optimized-fetch --prune
fi

if [[ ! -f "$KOUT/arch/arm64/boot/Image.gz" ]]; then
  KOUT="$KOUT" "$ROOT/scripts/build-kernel.sh" "$KSRC" a12_defconfig
fi

# Patches do projeto sobre repositorios da arvore: patches/lineage/<caminho>/*.patch
# (os repositorios originais nao sao alterados; os patches ficam so na copia local)
if [[ -d "$ROOT/patches/lineage" ]]; then
  while IFS= read -r -d '' dir; do
    proj="${dir#"$ROOT/patches/lineage/"}"
    for patch in "$dir"/*.patch; do
      subject=$(git mailinfo /dev/null /dev/null < "$patch" | sed -n 's/^Subject: //p')
      log=$(git -C "$TREE/$proj" log --format=%s -n 50)
      if grep -qxF "$subject" <<< "$log"; then
        echo "   ja aplicado em $proj: $subject"
      else
        echo ">> $proj: $(basename "$patch")"
        git -C "$TREE/$proj" -c user.name="GalaxyA12-LineageOS" -c user.email="a12-build@localhost" am -q --3way "$patch"
      fi
    done
  done < <(find "$ROOT/patches/lineage" -name '*.patch' -printf '%h\0' | sort -zu)
fi

# Device tree do projeto (copia, nao link: o Soong nao segue diretorios linkados)
if [[ -d "$ROOT/device/samsung/a12" ]]; then
  mkdir -p "$TREE/device/samsung"
  rsync -a --delete "$ROOT/device/samsung/a12/" "$TREE/device/samsung/a12/"
fi
[[ -f "$TREE/device/samsung/a12/BoardConfig.mk" ]] || {
  echo "Device tree ausente: sincronize android_device_samsung_a12" >&2
  exit 1
}

"$ROOT/scripts/prepare-aperture-depth.sh"

# Kernel novo do projeto (o kernel antigo em sources/samsung-a12 permanece intocado)
[[ -f "$KSRC/Makefile" ]] || { echo "Kernel nao encontrado em $KSRC" >&2; exit 1; }
if [[ "$KSRC" != "$TREE/kernel/samsung/mt6765" ]]; then
  rsync -a --delete --exclude .git "$KSRC/" "$TREE/kernel/samsung/mt6765/"
fi

# Pre-compilados
P="$TREE/device/samsung/a12-prebuilt"
mkdir -p "$P/dtb"
cp "$KOUT/arch/arm64/boot/Image.gz" "$P/Image.gz"
# O bootloader so aceita o dtbo assinado de fabrica ("SECURE CHECK FAIL: dtbo" com qualquer
# outro); ele e aplicado sobre este dtb. O dtb com o overlay ja embutido (.merge) passa do
# tamanho que o bootloader aceita e o aparelho reinicia antes do kernel, entao vai o dtb base,
# com os poucos ajustes que o dtbo de fabrica nao tem (pad-select do spi4) no proprio mt6765.dts.
cp "$KOUT/arch/arm64/boot/dts/mediatek/mt6765.dtb" "$P/dtb/mt6765.dtb"
# O DTBO recompilado e apenas diagnostico; o pacote instalavel precisa do original assinado.
a12_vendor_dtbo="$TREE/vendor/samsung/a12/firmware/dtbo-A125MUBS6CXJ1.img"
a12_stock_dtbo="${A12_STOCK_DTBO:-$a12_vendor_dtbo}"
# Compatibility fallback for an older checkout where the private vendor tree has
# not been synced yet. New builds should take the signed image from vendor.
if [[ ! -f "$a12_stock_dtbo" && -f "$WORK/firmware/A125MUBS6CXJ1/images/dtbo.img" ]]; then
  a12_stock_dtbo="$WORK/firmware/A125MUBS6CXJ1/images/dtbo.img"
fi
a12_stock_dtbo_size="$(stat -c %s "$a12_stock_dtbo" 2>/dev/null || echo 0)"
[[ -f "$a12_stock_dtbo" && ( "$a12_stock_dtbo_size" == 528320 || "$a12_stock_dtbo_size" == 8388608 ) ]] || {
  echo "DTBO original do A125M nao encontrado ou com tamanho inesperado: $a12_stock_dtbo" >&2
  exit 1
}
cmp -s "$a12_stock_dtbo" "$P/dtbo.img" || cp "$a12_stock_dtbo" "$P/dtbo.img"
sha256sum "$P/Image.gz" "$P/dtb/mt6765.dtb" "$P/dtbo.img"
# Apps de teste do F-Droid baixados em $WORK/apks (fora do Git): Fennec (Firefox) e phyphox
if compgen -G "$WORK/apks/org.mozilla.fennec_fdroid_*.apk" > /dev/null && compgen -G "$WORK/apks/de.rwth_aachen.phyphox_*.apk" > /dev/null; then
  mkdir -p "$P/apps"
  # Preserva os mtimes: tocar Android.bp sem mudar o conteudo invalida a analise do Soong.
  a12_fennec_apk="$(ls -t "$WORK"/apks/org.mozilla.fennec_fdroid_*.apk | head -1)"
  a12_phyphox_apk="$(ls -t "$WORK"/apks/de.rwth_aachen.phyphox_*.apk | head -1)"
  a12_fennec_expected_sha="${A12_FENNEC_SHA256:-$(<"$ROOT/manifests/fennec-apk.sha256")}"
  a12_fennec_input_sha="$(sha256sum "$a12_fennec_apk" | cut -d ' ' -f1)"
  [[ "$a12_fennec_input_sha" == "$a12_fennec_expected_sha" ]] || {
    echo "Fennec APK SHA-256 mismatch: expected $a12_fennec_expected_sha, got $a12_fennec_input_sha" >&2
    echo "Use the locked APK or explicitly set A12_FENNEC_SHA256 for a different version." >&2
    exit 1
  }
  cmp -s "$a12_fennec_apk" "$P/apps/FennecFDroid.apk" || cp "$a12_fennec_apk" "$P/apps/FennecFDroid.apk"
  cmp -s "$a12_phyphox_apk" "$P/apps/Phyphox.apk" || cp "$a12_phyphox_apk" "$P/apps/Phyphox.apk"
  # APK is signed and requests native library extraction. System apps are not
  # automatically extracted at boot, so stage the matching arm64 libraries.
  a12_fennec_sha="$(sha256sum "$P/apps/FennecFDroid.apk" | cut -d ' ' -f1)"
  a12_fennec_libdir="$P/apps/fennec-native/$a12_fennec_sha"
  mkdir -p "$a12_fennec_libdir"
  unzip -n -j "$P/apps/FennecFDroid.apk" 'lib/arm64-v8a/*.so' -d "$a12_fennec_libdir" >/dev/null
  if [[ -f "$ROOT/device/samsung/a12/prebuilt-apps.bp" ]]; then
    cmp -s "$ROOT/device/samsung/a12/prebuilt-apps.bp" "$P/apps/Android.bp" || cp "$ROOT/device/samsung/a12/prebuilt-apps.bp" "$P/apps/Android.bp"
  elif [[ -f "$TREE/device/samsung/a12/prebuilt-apps.bp" ]]; then
    cmp -s "$TREE/device/samsung/a12/prebuilt-apps.bp" "$P/apps/Android.bp" || cp "$TREE/device/samsung/a12/prebuilt-apps.bp" "$P/apps/Android.bp"
  fi
fi
echo "Arvore pronta em $TREE"
