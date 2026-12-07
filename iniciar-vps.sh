#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
mkdir -p out
javac --release 17 -d out $(find src/main/java -name '*.java')
exec java -cp out br.edu.avaliacao.HybridServer "${1:-5050}" "${2:-0.0.0.0}"
