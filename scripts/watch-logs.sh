#!/usr/bin/env bash
# Mostra ao vivo o log mais recente em $A12_WORK/logs (build, extracao de blobs, soong).
# Troca sozinho para o proximo log quando um novo comeca. Ctrl+C para sair; nao afeta o trabalho.
LOGS="${A12_WORK:-$HOME/a12-work}/logs"
cur=""
echo "Acompanhando $LOGS (Ctrl+C para sair)"
while true; do
  new=$(ls -t "$LOGS"/*.log 2>/dev/null | head -1)
  if [[ -n "$new" && "$new" != "$cur" ]]; then
    [[ -n "${pid:-}" ]] && kill "$pid" 2>/dev/null
    cur="$new"
    printf '\n===== %s =====\n' "$(basename "$cur")"
    tail -n 20 -F "$cur" | stdbuf -oL cut -c1-200 &
    pid=$!
  fi
  sleep 5
done
