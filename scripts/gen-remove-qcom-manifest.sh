#!/usr/bin/env bash
# Gera manifests/local_manifests/a12-remove-qcom.xml, que tira da arvore do LineageOS o codigo Qualcomm
# (o Galaxy A12 e MediaTek). Motivo: a analise do Soong passa de 24 GB de RAM com a arvore completa,
# o limite pratico de um PC com 32 GB rodando WSL.
# Uso: scripts/gen-remove-qcom-manifest.sh   (depois: setup-lineage-tree.sh copia o manifest e faz o sync)
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
TREE="${LINEAGE_TREE:-${A12_WORK:-$HOME/a12-work}/lineage}"
OUT="$ROOT/manifests/local_manifests/a12-remove-qcom.xml"

# remove temporariamente o manifest antigo para listar a arvore completa
rm -f "$TREE/.repo/local_manifests/a12-remove-qcom.xml"
mapfile -t names < <(cd "$TREE" && repo list 2>/dev/null \
  | awk -F' : ' '$1 ~ /^(hardware\/qcom-caf\/|hardware\/qcom\/|vendor\/qcom\/opensource\/|device\/qcom\/)/ {print $2}' | sort -u)

{
  echo '<?xml version="1.0" encoding="UTF-8"?>'
  echo '<!-- Gerado por scripts/gen-remove-qcom-manifest.sh: codigo Qualcomm fora da arvore do Galaxy A12 (MT6765). -->'
  echo '<manifest>'
  for n in "${names[@]}"; do echo "  <remove-project name=\"$n\" />"; done
  echo '</manifest>'
} > "$OUT"
echo "${#names[@]} projetos removidos em $OUT"
