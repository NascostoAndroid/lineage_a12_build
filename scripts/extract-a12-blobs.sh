#!/usr/bin/env bash
# Extrai os blobs do Galaxy A12 do firmware de fabrica desmontado para vendor/samsung/{a12,mt6765-common}
# usando o extract-utils do LineageOS (gera as listas antes com gen-a12-blob-lists.sh). Os blobs nunca entram no Git do projeto.
#
# Uso: scripts/extract-a12-blobs.sh [dump]   (dump com system/ vendor/ odm/ product/)
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
WORK="${A12_WORK:-$HOME/a12-work}"
DUMP="${1:-$WORK/firmware/A125MUBS6CXJ1/dump}"
TREE="${LINEAGE_TREE:-$WORK/lineage}"

"$ROOT/scripts/gen-a12-blob-lists.sh" "$DUMP"
"$ROOT/scripts/setup-lineage-tree.sh" --no-sync
# Blobs com hash fixo (secoes do Tab A7 Lite mantidas em gen-a12-blob-lists.sh) vem do Git do
# vendor comum: restaura a arvore de trabalho para o extract-utils encontrar o arquivo certo.
git -C "$TREE/vendor/samsung/mt6765-common" checkout -q HEAD -- .
cd "$TREE/device/samsung/a12"
PYTHONPATH=../../../tools/extract-utils python3 extract-files.py "$DUMP"
du -sh "$TREE/vendor/samsung/a12" "$TREE/vendor/samsung/mt6765-common"
