#!/bin/bash
# Redis micro-benchmarks on the sandbox DB only (localhost:6379/1).
# No R2, no app code - pure Redis numbers for the pitch bar.
set -euo pipefail
redis-cli -n 1 FLUSHDB
redis-benchmark -n 10000 -t set,get,incr -q --dbnum 1
echo "--- latency history (1s samples) ---"
redis-cli --latency-history -i 1 -n 1 | head -n 10
redis-cli -n 1 FLUSHDB
echo OK
