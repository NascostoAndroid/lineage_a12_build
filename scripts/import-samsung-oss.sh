#!/usr/bin/env bash
# Reconstroi o kernel oficial do SM-A125M (Samsung Open Source) como repositorio Git rastreavel:
#   commit 1 / tag A125MUBU4CVL3  = Kernel.tar.gz de SM-A125M_12_Opensource.zip
#   commit 2 / tag A125MUBS6CXJ1  = atualizacao A125MUBS6CXJ1_kernel.tar.gz aplicada por cima
# Os zips nao podem ser baixados automaticamente (o site exige aceitar os termos);
# baixe em https://opensource.samsung.com/ e informe a pasta.
#
# Uso: scripts/import-samsung-oss.sh <pasta_com_os_zips> [destino]
# Padrao do destino: $A12_WORK/sources/samsung-a12/kernel-oss-A125M
set -euo pipefail

SRC="${1:?informe a pasta com SM-A125M_12_Opensource.zip e o zip da CXJ1 (ou SM-A125M.zip)}"
WORK="${A12_WORK:-$HOME/a12-work}"
DEST="${2:-$WORK/sources/samsung-a12/kernel-oss-A125M}"

FULL_ZIP=SM-A125M_12_Opensource.zip
FULL_SHA=313a26a155e9d4caab680bff9476e268aff128b6555d111e36a78c14c596fc8b
CXJ1_ZIP=SM-A125M_12_Opensource_A125MUBS6CXJ1_A125MUBS6CXJ2.zip
CXJ1_SHA=3b1f3f2c3c7ca0b53c59330336eec5dbd3a7426a73e7811b216d21129bb67fcc

tmp=$(mktemp -d)
trap 'chmod -R u+w "$tmp" 2>/dev/null; rm -rf "$tmp"' EXIT

# O navegador pode entregar os dois zips dentro de um SM-A125M.zip
if [[ ! -f "$SRC/$FULL_ZIP" && -f "$SRC/SM-A125M.zip" ]]; then
  unzip -q "$SRC/SM-A125M.zip" -d "$tmp/outer"
  SRC="$tmp/outer"
fi
echo "$FULL_SHA  $SRC/$FULL_ZIP" | sha256sum -c -
echo "$CXJ1_SHA  $SRC/$CXJ1_ZIP" | sha256sum -c -

[[ -e "$DEST" ]] && { echo "Destino ja existe: $DEST" >&2; exit 1; }

unzip -q "$SRC/$FULL_ZIP" -d "$tmp/full"
unzip -q "$SRC/$CXJ1_ZIP" -d "$tmp/cxj1"
mkdir -p "$DEST" "$tmp/cxj1/tree"
tar -xzf "$tmp/full/Kernel.tar.gz" -C "$DEST"
tar -xzf "$tmp/cxj1/A125MUBS6CXJ1_kernel.tar.gz" -C "$tmp/cxj1/tree"
chmod -R u+w "$DEST"

# Datas e autor fixos para que o hash dos commits seja o mesmo em qualquer maquina
export GIT_AUTHOR_NAME="Samsung Open Source (import)" GIT_AUTHOR_EMAIL="noreply@invalid"
export GIT_COMMITTER_NAME="$GIT_AUTHOR_NAME" GIT_COMMITTER_EMAIL="$GIT_AUTHOR_EMAIL"
cd "$DEST"
git init -q -b oss

export GIT_AUTHOR_DATE="2023-05-09T23:35:00+00:00" GIT_COMMITTER_DATE="2023-05-09T23:35:00+00:00"
git add -A
git commit -q -m "Import: $FULL_ZIP (Kernel.tar.gz, base A125MUBU4CVL3, Linux 4.19.188)

Fonte: https://opensource.samsung.com/
SHA-256 zip: $FULL_SHA"
git tag A125MUBU4CVL3

cp -a --remove-destination "$tmp/cxj1/tree/Kernel/." "$DEST/"
chmod -R u+w "$DEST"
export GIT_AUTHOR_DATE="2026-06-25T06:17:00+00:00" GIT_COMMITTER_DATE="2026-06-25T06:17:00+00:00"
git add -A
git commit -q -m "Overlay: A125MUBS6CXJ1 ($CXJ1_ZIP)

Aplicado sobre A125MUBU4CVL3 conforme A125MUBS6CXJ1_kernel.txt.
SHA-256 zip: $CXJ1_SHA"
git tag A125MUBS6CXJ1

echo "Arvore A125MUBS6CXJ1: $(git rev-parse 'HEAD^{tree}')"
git log --oneline --decorate
