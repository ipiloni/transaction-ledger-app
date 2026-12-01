#!/usr/bin/env bash
# Runs a k6 scenario in Docker against the docker compose stack.
#
#   loadtest/run.sh capacity|stress|abuse [extra k6 args, e.g. -e RATE=500]
#
# capacity and stress need the per-client rate limits out of the way, otherwise the limiter
# (correctly) throttles the single load generator. Start the stack for them with:
#   RATE_LIMIT_AUTH_PER_MINUTE=100000 RATE_LIMIT_IP_PER_MINUTE=10000000 \
#   RATE_LIMIT_USER_PER_MINUTE=1000000 docker compose up -d
# abuse must run against the default limits: plain `docker compose up -d`.
#
# Output and summaries go to loadtest/results/. The exit code is non-zero if a threshold failed.
set -uo pipefail

scenario="${1:?usage: loadtest/run.sh capacity|stress|abuse [k6 args]}"
shift
root="$(cd "$(dirname "$0")" && pwd)"
results="$root/results"
mkdir -p "$results"
network="${K6_NETWORK:-transaction-ledger_default}"
mount="$root"
if command -v cygpath > /dev/null; then mount="$(cygpath -w "$root")"; fi  # Git Bash on Windows
run_id="$(date +%s)"

k6() {  # k6 <output-name> [k6 args...]
  local name="$1"
  shift
  MSYS_NO_PATHCONV=1 docker run --rm -i --network "$network" -v "$mount:/scripts" -e RUN_ID="$run_id" \
    grafana/k6:2.4.0 run "/scripts/$scenario.js" --summary-export "/scripts/results/$name-summary.json" "$@" \
    > "$results/$name-output.txt" 2>&1
}

if [ "$scenario" = abuse ]; then
  # Legitimate client and attackers in separate containers, i.e. from different source IPs.
  k6 abuse-legit -e ROLE=legit "$@" & legit=$!
  k6 abuse-attack -e ROLE=attack "$@" & attack=$!
  status=0
  wait "$legit" || status=1
  wait "$attack" || status=1
  tail -n 60 "$results/abuse-legit-output.txt" "$results/abuse-attack-output.txt"
  exit "$status"
fi

k6 "$scenario" "$@"
status=$?
tail -n 60 "$results/$scenario-output.txt"
exit "$status"
