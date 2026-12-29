#!/usr/bin/env bash
# Build experimental do LineageOS 22.2 para o Galaxy A12 (lineage_a12). So gera arquivos no PC.
# Uso: scripts/build-lineage.sh [alvo]   (padrao: bacon = zip instalavel + imagens)
# Requer scripts/setup-lineage-tree.sh antes.
set -euo pipefail

WORK="${A12_WORK:-$HOME/a12-work}"
TREE="${LINEAGE_TREE:-$WORK/lineage}"
TARGET="${1:-bacon}"
VARIANT="${VARIANT:-userdebug}"
RELEASE="${RELEASE:-bp1a}"

# Match in-container.sh even when this script is invoked with docker exec. The
# current A12 camera port requires the experimental debug boot configuration.
export A12_DEBUG_BOOT="${A12_DEBUG_BOOT:-1}"
echo "A12_DEBUG_BOOT=$A12_DEBUG_BOOT (1 enables the experimental permissive SELinux boot)"

# soong_build precisa de ~22-24 GB na analise. GOGC/GOMEMLIMIT nao reduzem isso (o heap vivo e
# maior) e so deixam a analise mais lenta, por isso nao sao usados. Ver .wslconfig (25 GB).
export USE_CCACHE=1 CCACHE_EXEC=/usr/bin/ccache CCACHE_DIR="${CCACHE_DIR:-$WORK/ccache}"
mkdir -p "$CCACHE_DIR"
ccache -M "${CCACHE_SIZE:-50G}" >/dev/null

# Um "repo sync" desfaz os patches locais; confere que todos estao aplicados antes de compilar
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
while IFS= read -r patch; do
  proj=$(dirname "${patch#"$ROOT/patches/lineage/"}")
  subject=$(git mailinfo /dev/null /dev/null < "$patch" | sed -n 's/^Subject: //p')
  log=$(git -C "$TREE/$proj" log --format=%s -n 50)
  if ! grep -qxF "$subject" <<< "$log"; then
    echo "Patch nao aplicado em $proj: $subject" >&2
    echo "Rode scripts/extract-a12-blobs.sh (ou setup-lineage-tree.sh --no-sync) antes." >&2
    exit 1
  fi
done < <(find "$ROOT/patches/lineage" -name '*.patch' 2>/dev/null | sort)

cd "$TREE"
set +u
# shellcheck disable=SC1091
source build/envsetup.sh
lunch "lineage_a12-$RELEASE-$VARIANT"
set -u
mkdir -p "$WORK/logs"
log="$WORK/logs/build-$(date +%Y%m%d-%H%M%S).log"
echo "Log: $log"
m "$TARGET" -j"${JOBS:-$(nproc)}" 2>&1 | tee "$log"
ls -l "$OUT"/*.zip "$OUT"/*.img 2>/dev/null || true
