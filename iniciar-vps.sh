#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
mkdir -p out
javac --release 17 -d out $(find src/main/java -name '*.java')
if [[ -z ${HYBRID_TOKEN:-} ]]; then
  read -r -s -p 'Token do servidor (minimo 16 caracteres): ' HYBRID_TOKEN
  echo
  export HYBRID_TOKEN
fi
exec java -cp out br.edu.avaliacao.HybridServer "${1:-5050}" "${2:-127.0.0.1}"
