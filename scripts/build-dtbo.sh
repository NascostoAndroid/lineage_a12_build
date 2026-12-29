#!/usr/bin/env bash
# Compila as overlays da placa Galaxy A12 (arch/arm64/boot/dts/samsung/a12) e monta o dtbo.img.
# O pacote da Samsung traz as DTS mas nao a regra de build; este script reproduz o dtbo de fabrica.
# Requer um build do kernel antes (usa o dtc compilado em $KOUT/scripts/dtc/dtc).
#
# Uso: scripts/build-dtbo.sh [diretorio_do_kernel] [saida_do_kernel]
set -euo pipefail

WORK="${A12_WORK:-$HOME/a12-work}"
KDIR="${1:-$WORK/sources/samsung-a12/kernel-oss-A125M}"
KOUT="${2:-$WORK/out/kernel-$(basename "$KDIR")-a12}"
OUT="${OUT:-$KOUT/dtbo}"
CLANG_DIR="${CLANG_DIR:-$WORK/toolchains/clang-r383902}"
DTC="$KOUT/scripts/dtc/dtc"

# mkdtboimg.py do AOSP (system/libufdt, tag android-12.0.0_r1), so biblioteca padrao do Python
MKDTBO_URL="https://android.googlesource.com/platform/system/libufdt/+/refs/tags/android-12.0.0_r1/utils/src/mkdtboimg.py?format=TEXT"
MKDTBO_SHA256="ee2e874aab19a55b6b7eba1824aa232a0084ece2438c6646818be44e5b0541e0"
MKDTBO="$WORK/toolchains/libufdt/mkdtboimg.py"

# Revisoes da placa e faixa de board revision (custom0..custom1) de cada entrada,
# na mesma ordem e com os mesmos valores do dtbo.img de fabrica.
REVS=(00 01 03 04 06 07)
CUSTOM0=(0 1 3 4 6 7)
CUSTOM1=(0 2 3 5 6 32)

[[ -x "$DTC" ]] || { echo "dtc nao encontrado em $DTC; rode scripts/build-kernel.sh antes" >&2; exit 1; }

if [[ ! -f "$MKDTBO" ]]; then
  mkdir -p "$(dirname "$MKDTBO")"
  curl -fsSL "$MKDTBO_URL" | base64 -d > "$MKDTBO"
fi
echo "$MKDTBO_SHA256  $MKDTBO" | sha256sum -c -

mkdir -p "$OUT"
args=()
for i in "${!REVS[@]}"; do
  r=${REVS[$i]}
  src="$KDIR/arch/arm64/boot/dts/samsung/a12/a12_eur_open_w00_r$r.dts"
  "$CLANG_DIR/bin/clang" -E -nostdinc \
    -I"$KDIR/arch/arm64/boot/dts" -I"$KDIR/scripts/dtc/include-prefixes" -I"$KDIR/include" \
    -undef -D__DTS__ -x assembler-with-cpp -o "$OUT/r$r.pre.dts" "$src"
  "$DTC" -@ -q -I dts -O dtb -o "$OUT/a12_r$r.dtbo" "$OUT/r$r.pre.dts"
  args+=("$OUT/a12_r$r.dtbo" "--custom0=${CUSTOM0[$i]}" "--custom1=${CUSTOM1[$i]}")
  echo "r$r: $(stat -c %s "$OUT/a12_r$r.dtbo") bytes"
done

python3 -I "$MKDTBO" create "$OUT/dtbo.img" --page_size=2048 "${args[@]}"
echo "dtbo.img: $(sha256sum "$OUT/dtbo.img" | cut -d' ' -f1)"
