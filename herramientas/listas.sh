#!/bin/bash
# Baja las listas del bloqueador y las deja dentro del APK, para que bloquee
# desde la primera vez que se abre, aunque no haya internet.
set -euo pipefail
destino="$(cd "$(dirname "$0")/.." && pwd)/app/src/main/assets/listas"
mkdir -p "$destino"
baja() {
  curl -fsSL --retry 4 --retry-delay 5 --max-time 120 \
    "https://filters.adtidy.org/extension/chromium/filters/$1.txt" -o "$destino/$1.txt"
  reglas=$(grep -cv '^!' "$destino/$1.txt" || true)
  [ "$reglas" -gt 500 ] || { echo "La lista $1 vino vacía"; exit 1; }
  echo "$1: $reglas reglas, $(du -h "$destino/$1.txt" | cut -f1)"
}
baja 2   # AdGuard Base
baja 9   # AdGuard español y portugués
baja 3   # AdGuard contra rastreadores
date +%s%3N > "$destino/fecha.txt"
