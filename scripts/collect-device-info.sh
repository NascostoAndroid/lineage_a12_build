#!/usr/bin/env bash
# Coleta informacoes do aparelho conectado via adb usando APENAS comandos de leitura.
# Nao grava, nao apaga, nao reinicia e nao altera nada no telefone.
#
# Uso: scripts/collect-device-info.sh [pasta_de_saida]
# Padrao: $A12_WORK/device-info/<data> (fora do Git: contem numero de serie e dados pessoais).
set -euo pipefail
export MSYS_NO_PATHCONV=1

OUT="${1:-${A12_WORK:-$HOME/a12-work}/device-info/$(date +%Y%m%d-%H%M%S)}"
mkdir -p "$OUT"

state=$(adb get-state 2>/dev/null || true)
if [[ "$state" != "device" ]]; then
  echo "Nenhum aparelho autorizado via adb (estado: ${state:-nenhum})." >&2
  exit 1
fi

run() { local file="$1"; shift; adb shell "$@" > "$OUT/$file" 2>&1 || true; }

run getprop.txt getprop
run meminfo.txt cat /proc/meminfo
run cpuinfo.txt cat /proc/cpuinfo
run version.txt cat /proc/version
run df.txt df -h
run mount.txt mount
run by-name.txt ls -l /dev/block/by-name/
run fstab.mt6765 cat /vendor/etc/fstab.mt6765
run vintf-ls.txt ls -R /vendor/etc/vintf/
run vendor-manifest.xml cat /vendor/etc/vintf/manifest.xml
run vendor-hw.txt ls /vendor/lib64/hw /vendor/lib/hw /vendor/lib64/egl
run vendor-bin-hw.txt ls /vendor/bin/hw
run vendor-init.txt ls /vendor/etc/init
run vendor-firmware.txt ls /vendor/firmware
run sensors.txt dumpsys sensorservice
run lshal.txt lshal -i

# Remove identificadores pessoais antes de qualquer uso em documentacao
grep -vE "serialno|ro.boot.ap_serial|ro.serialno|imei|meid|bt.addr|wifimac|ro.boot.uid" "$OUT/getprop.txt" > "$OUT/getprop.sanitized.txt" || true
echo "Saida em $OUT (use getprop.sanitized.txt para documentacao)"
