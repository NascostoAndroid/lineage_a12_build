#!/usr/bin/env bash
# Roda um comando do projeto dentro do container a12-build (docker/Dockerfile).
# Nada e instalado no host: o host so precisa do Docker.
#
# Uso: scripts/in-container.sh [-d nome] comando...
#   -d nome  roda em segundo plano (docker run -d) com esse nome de container
# Exemplos:
#   scripts/in-container.sh scripts/build-lineage.sh
#   scripts/in-container.sh -d a12-build-lineage scripts/build-lineage.sh
#
# Monta $A12_WORK (padrao: a pasta acima do repositorio) em /work e o repositorio em /project.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
WORK="${A12_WORK:-$(dirname "$ROOT")}"
IMAGE="${A12_IMAGE:-a12-build}"

detach=()
if [[ "${1:-}" == "-d" ]]; then
  detach=(-d --name "$2"); shift 2
else
  detach=(--rm -i); [[ -t 0 ]] && detach+=(-t)
fi
[[ $# -gt 0 ]] || set -- bash

if ! docker image inspect "$IMAGE" >/dev/null 2>&1; then
  docker build -f "$ROOT/docker/Dockerfile" --build-arg UID="$(id -u)" --build-arg GID="$(id -g)" \
    -t "$IMAGE" "$ROOT"
fi

# HOME persistente em /work/.container-home (config do git e do repo).
# a12-work tambem fica em /home/builder/a12-work, o caminho no WSL, que ainda aparece em
# arquivos gerados nos builds antigos.
mkdir -p "$WORK/.container-home"
# Chave publica do adb do PC (scripts/flash-container.sh) dentro da arvore, fora do Git:
# o Soong so aceita PRODUCT_ADB_KEYS dentro da arvore do codigo.
adbkey=()
pre="$WORK/lineage/device/samsung/a12-prebuilt"
if [[ -f "$WORK/.flash-home/.android/adbkey.pub" && -d "$pre" ]]; then
  cmp -s "$WORK/.flash-home/.android/adbkey.pub" "$pre/adbkey.pub" || cp "$WORK/.flash-home/.android/adbkey.pub" "$pre/adbkey.pub"
  adbkey=(-e A12_ADB_KEYS=device/samsung/a12-prebuilt/adbkey.pub)
fi
exec docker run "${detach[@]}" \
  -v "$WORK:/work" -v "$WORK:/home/builder/a12-work" -v "$ROOT:/project" \
  -e A12_WORK=/work -e CCACHE_DIR=/work/ccache -e CCACHE_SIZE="${CCACHE_SIZE:-30G}" \
  -e HOME=/work/.container-home -e JOBS="${JOBS:-}" "${adbkey[@]}" \
  -e A12_DEBUG_BOOT="${A12_DEBUG_BOOT:-1}" \
  -w /project "$IMAGE" "$@"
