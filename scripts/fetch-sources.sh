#!/usr/bin/env bash
# Baixa as fontes de terceiros listadas em manifests/sources.tsv, cada uma no commit fixado,
# e gera manifests/sources.lock.md com licenca, data do ultimo commit e estado.
#
# Uso:
#   scripts/fetch-sources.sh            # clona/atualiza em $A12_WORK/sources (padrao: ~/a12-work)
#   scripts/fetch-sources.sh --check    # so confirma que cada commit existe no remoto (CI)
#   ONLY=grupo/nome scripts/fetch-sources.sh   # baixa so uma fonte (CI de kernel); nao reescreve o lock
#
# Os repositorios originais nunca sao alterados: cada clone fica no commit fixado, em modo "detached".
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
LIST="$ROOT/manifests/sources.tsv"
LOCK="$ROOT/manifests/sources.lock.md"
WORK="${A12_WORK:-$HOME/a12-work}"
MODE="${1:-fetch}"

fail=0
rows=()

detect_license() {
  local dir="$1" f
  for f in COPYING LICENSE LICENSE.md LICENSE.txt NOTICE MODULE_LICENSE_APACHE2; do
    if [[ -e "$dir/$f" ]]; then
      if grep -qiE "GNU GENERAL PUBLIC LICENSE" "$dir/$f" 2>/dev/null; then echo "GPL-2.0 ($f)"; return; fi
      if grep -qiE "Apache License" "$dir/$f" 2>/dev/null; then echo "Apache-2.0 ($f)"; return; fi
      echo "ver $f"; return
    fi
  done
  # Sem arquivo de licenca: procura cabecalho SPDX nos arquivos de build
  local spdx
  spdx=$(grep -rhoE "SPDX-License-Identifier: *[A-Za-z0-9.+-]+" --include='*.mk' --include='*.bp' --include='*.py' "$dir" 2>/dev/null \
         | sed 's/.*: *//' | sort | uniq -c | sort -rn | head -1 | awk '{print $2}')
  if [[ -n "$spdx" ]]; then echo "$spdx (cabecalhos SPDX, sem arquivo LICENSE)"; else echo "sem licenca declarada"; fi
}

while IFS=$'\t' read -r group name url branch commit depth use; do
  [[ -z "${group// }" || "$group" == \#* ]] && continue
  [[ -n "${ONLY:-}" && "$group/$name" != "$ONLY" ]] && continue

  if [[ "$MODE" == "--check" ]]; then
    tmp=$(mktemp -d)
    git -C "$tmp" init -q
    if git -C "$tmp" fetch -q --depth 1 --filter=blob:none "$url" "$commit" 2>/dev/null; then
      tip=$(git ls-remote "$url" "refs/heads/$branch" | cut -c1-40)
      note="ok"; [[ "$tip" != "$commit" ]] && note="ok (branch avancou para ${tip:0:10})"
      echo "[$note] $group/$name ${commit:0:10}"
    else
      echo "[FALHOU] $group/$name: commit $commit nao encontrado em $url" >&2
      fail=1
    fi
    rm -rf "$tmp"
    continue
  fi

  dest="$WORK/sources/$group/$name"
  if [[ ! -d "$dest/.git" ]]; then
    echo ">> $group/$name ($branch @ ${commit:0:10})"
    mkdir -p "$dest"
    git -C "$dest" init -q
    git -C "$dest" remote add origin "$url"
  fi
  if [[ "$(git -C "$dest" rev-parse -q --verify HEAD 2>/dev/null || true)" != "$commit" ]]; then
    if [[ "$depth" == "0" ]]; then
      git -C "$dest" fetch -q origin "refs/heads/$branch:refs/remotes/origin/$branch"
      git -C "$dest" fetch -q origin "$commit" 2>/dev/null || true
    else
      git -C "$dest" fetch -q --depth "$depth" origin "$commit"
    fi
    git -C "$dest" -c advice.detachedHead=false checkout -q "$commit"
  fi
  head=$(git -C "$dest" rev-parse HEAD)
  if [[ "$head" != "$commit" ]]; then
    echo "ERRO: $dest esta em $head, esperado $commit" >&2; fail=1; continue
  fi
  date=$(git -C "$dest" log -1 --format=%cs "$commit")
  lic=$(detect_license "$dest")
  size=$(du -sh "$dest" 2>/dev/null | cut -f1)
  age=$(( ( $(date +%s) - $(git -C "$dest" log -1 --format=%ct "$commit") ) / 86400 ))
  if (( age <= 180 )); then state="ativo"; elif (( age <= 730 )); then state="pouco ativo"; else state="parado"; fi
  hist="completo"; [[ "$depth" != "0" ]] && hist="raso (depth $depth)"
  rows+=("| $group | $name | [$(basename "$url")]($url) | $branch | \`${commit:0:12}\` | $date | $state | $lic | $hist, $size | $use |")
done < "$LIST"

if [[ "$MODE" == "--check" ]]; then exit $fail; fi
if [[ -n "${ONLY:-}" ]]; then
  [[ ${#rows[@]} -eq 1 ]] || { echo "Fonte $ONLY nao encontrada em $LIST" >&2; exit 1; }
  exit $fail
fi

{
  echo "# Fontes de terceiros (lock)"
  echo
  echo "Gerado por \`scripts/fetch-sources.sh\` em $(date -u +%Y-%m-%d). Fonte da verdade: \`manifests/sources.tsv\`."
  echo "Manutencao: ativo = commit fixado com ate 180 dias; pouco ativo = ate 2 anos; parado = mais antigo."
  echo "Os clones ficam fora do Git do projeto, em \`\$A12_WORK/sources/<grupo>/<nome>\`, cada um no commit fixado."
  echo
  echo "| Grupo | Nome | Repositorio | Branch | Commit | Data do commit | Manutencao | Licenca detectada | Historico, tamanho | Utilidade para o SM-A125M |"
  echo "| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |"
  printf '%s\n' "${rows[@]}"
} > "$LOCK"
echo "Lock escrito em $LOCK"
exit $fail
