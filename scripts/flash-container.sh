#!/usr/bin/env bash
# Roda Heimdall ou adb no container a12-flash, com acesso ao USB do host.
# Nada e instalado no host. Os arquivos de $A12_WORK/flash ficam em /work/flash.
#
# Exemplos:
#   scripts/flash-container.sh heimdall detect
#   scripts/flash-container.sh heimdall flash --recovery recovery.img --vbmeta vbmeta.img --no-reboot
#   scripts/flash-container.sh adb sideload lineage-22.2-20261219-UNOFFICIAL-a12.zip
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
WORK="${A12_WORK:-$(dirname "$ROOT")}"
IMAGE=a12-flash

if ! docker image inspect "$IMAGE" >/dev/null 2>&1; then
  docker build -f "$ROOT/docker/Dockerfile.flash" -t "$IMAGE" "$ROOT/docker"
fi
tty=(-i); [[ -t 0 ]] && tty+=(-t)
# Chave do adb guardada em $WORK/.flash-home (o telefone so pede autorizacao uma vez);
# no fim os arquivos voltam a ser do usuario do host.
mkdir -p "$WORK/.flash-home"
exec docker run --rm "${tty[@]}" --privileged -v /dev/bus/usb:/dev/bus/usb \
  -v "$WORK:/work" -w /work/flash -e HOME=/work/.flash-home \
  -e HOST_UID="$(id -u)" -e HOST_GID="$(id -g)" "$IMAGE" \
  bash -c '"$@"; rc=$?; chown -R "$HOST_UID:$HOST_GID" /work/.flash-home; exit $rc' _ "$@"
