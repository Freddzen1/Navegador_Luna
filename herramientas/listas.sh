#!/bin/bash
# Baja las listas del bloqueador y las deja armadas dentro del APK, para que bloquee
# desde la primera vez que se abre, aunque no haya internet y aunque el celular sea modesto.
set -euo pipefail
raiz="$(cd "$(dirname "$0")/.." && pwd)"
destino="$raiz/app/src/main/assets/listas"
taller="$(mktemp -d)"
mkdir -p "$destino"

motor="$raiz/adblock-client/src/main/cpp/third-party"
g++ -std=c++11 -O2 -w -funsigned-char -include functional -I"$motor/ad-block" -I"$motor" -o "$taller/armar" "$raiz/herramientas/armar_lista.cpp" \
  "$motor"/ad-block/{ad_block_client,cosmetic_filter,filter,no_fingerprint_domain,context_domain,protocol}.cc \
  "$motor"/bloom-filter-cpp/BloomFilter.cpp "$motor"/hashset-cpp/{hashFn,hash_set}.cc

baja() {
  curl -fsSL --retry 4 --retry-delay 5 --max-time 120 \
    "https://filters.adtidy.org/extension/chromium/filters/$1.txt" -o "$taller/$1.txt"
  reglas=$(grep -cv '^!' "$taller/$1.txt" || true)
  [ "$reglas" -gt 500 ] || { echo "La lista $1 vino vacía"; exit 1; }
  "$taller/armar" "$taller/$1.txt" "$destino/$1.dat" > "$destino/$1.cuantas"
  # Las reglas que son una expresión regular las lee la app aparte.
  grep -aE '^(@@)?/' "$taller/$1.txt" > "$destino/$1.regex" || true
  echo "$1: $reglas reglas, $(cat "$destino/$1.cuantas") armadas, $(du -h "$destino/$1.dat" | cut -f1)"
}
baja 2   # AdGuard Base
baja 9   # AdGuard español y portugués
baja 3   # AdGuard contra rastreadores
date +%s%3N > "$destino/fecha.txt"
rm -r "$taller"
