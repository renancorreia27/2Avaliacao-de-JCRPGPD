#!/usr/bin/env bash
set -euo pipefail

if [ "$#" -ne 6 ]; then
  echo "Uso: ./run-local.sh <squares|primes> <concurrent|parallel> <N> <workers> <blockSize> <parallelism>"
  exit 1
fi
OP="$1"; MODE="$2"; N="$3"; WORKERS="$4"; BLOCK="$5"; PAR="$6"
PORT="${PORT:-5050}"
mkdir -p out logs
if [ "${SKIP_COMPILE:-0}" != "1" ]; then
  javac -d out src/main/java/br/edu/avaliacao/*.java
fi
java -Dfile.encoding=UTF-8 -cp out br.edu.avaliacao.Coordinator "$OP" "$MODE" "$N" "$WORKERS" "$BLOCK" "$PORT" "$PAR" > logs/coordinator.log 2>&1 &
COORD_PID=$!
PIDS=()
cleanup() {
  for p in "${PIDS[@]:-}"; do kill "$p" 2>/dev/null || true; done
  kill "$COORD_PID" 2>/dev/null || true
}
trap cleanup EXIT
sleep 0.5
for ((i=1; i<=WORKERS; i++)); do
  if [ -n "${CPU_MASK:-}" ]; then
    taskset -c "$CPU_MASK" java -Dfile.encoding=UTF-8 -cp out br.edu.avaliacao.Worker 127.0.0.1 "$PORT" > "logs/worker-${i}.log" 2>&1 &
  else
    java -Dfile.encoding=UTF-8 -cp out br.edu.avaliacao.Worker 127.0.0.1 "$PORT" > "logs/worker-${i}.log" 2>&1 &
  fi
  PIDS+=("$!")
done
for p in "${PIDS[@]}"; do wait "$p"; done
wait "$COORD_PID"
cat logs/coordinator.log
