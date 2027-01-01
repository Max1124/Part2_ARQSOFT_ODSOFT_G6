#!/usr/bin/env bash
# Rolling rollout of one image tag to an environment, one process at a time.
# Each service has a Command (-c) and a Query (-q) instance, so the other one keeps answering while one is replaced.
# Every replaced process must become healthy before the next one starts. If one fails, every process already
# changed goes back to the previous tag.
# Usage: deploy/p2/rollout.sh <staging|prod> <image-tag>
set -euo pipefail

env="${1:?environment (staging|prod)}"
tag="${2:?image tag}"

case "$env" in
  staging) port=18090 ;;
  prod)    port=18100 ;;
  *) echo "Unknown environment: $env" >&2; exit 2 ;;
esac

cd "$(dirname "$0")/../.."
project="lms-${env}"
state="deploy/p2/.${env}.tag"
previous="$(cat "$state" 2>/dev/null || echo local)"
# Q first: the C answers the reads while a Q restarts. books goes first among the C because the others use its events.
processes=(books-q authors-q genres-q readers-q lending-q users-q books-c authors-c genres-c readers-c lending-c users-c)

dc() { local t="$1"; shift; IMAGE_TAG="$t" PORT="$port" docker compose -p "$project" -f compose.yaml -f deploy/p2/compose.env.yaml "$@"; }

wait_healthy() {
  for _ in $(seq 1 60); do
    if [ "$(dc "$2" ps "$1" --format '{{.Health}}')" = "healthy" ]; then return 0; fi
    sleep 5
  done
  return 1
}

changed=()
rollback() {
  echo "Rollout failed, going back to ${previous}" >&2
  for p in "${changed[@]}"; do
    dc "$previous" up -d --no-deps --no-build "$p" || true
  done
  exit 1
}

dc "$tag" up -d --no-build rabbitmq mailpit

# First deployment: a Q is only healthy after it has the history of all six services, so nothing can be replaced one by one.
# Start every process, then wait for all of them.
if [ -z "$(dc "$tag" ps -q --status running books-c)" ]; then
  echo "Fresh environment: starting every process with ${tag}"
  dc "$tag" up -d --no-build "${processes[@]}"
  for p in "${processes[@]}"; do
    wait_healthy "$p" "$tag" || { echo "${p} did not become healthy" >&2; exit 1; }
  done
  processes=()
fi

for p in "${processes[@]}"; do
  echo "Replacing ${p} with ${tag}"
  changed+=("$p")
  dc "$tag" up -d --no-deps --no-build "$p"
  wait_healthy "$p" "$tag" || rollback
done
dc "$tag" up -d --no-build gateway

for _ in $(seq 1 30); do
  if curl -fsS -o /dev/null "http://localhost:${port}/health"; then
    echo "$tag" > "$state"
    echo "${env} runs ${tag} on port ${port}"
    exit 0
  fi
  sleep 2
done
rollback
