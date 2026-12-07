#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
BUILD="$(mktemp -d)"
trap 'rm -rf -- "$BUILD"' EXIT

javac -encoding UTF-8 -d "$BUILD" "$ROOT"/src/main/java/br/edu/avaliacao/*.java
java -cp "$BUILD" br.edu.avaliacao.Benchmark "$@"
