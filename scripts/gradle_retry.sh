#!/usr/bin/env bash
# Run the Gradle wrapper with bounded retries.
#
# CI occasionally sees a transient artifact/plugin resolution failure (a 10 s
# network blip turns into `UnknownPluginException`), which is never a real code
# problem. Retrying the same task keeps those blips from reddening the pipeline.
#
# Usage: scripts/gradle_retry.sh <log-file> <gradle-args...>
# Env:   GRADLE_ATTEMPTS (default 3), GRADLE_RETRY_DELAY (default 30 seconds)
set -uo pipefail

LOG="${1:?usage: gradle_retry.sh <log-file> <gradle-args...>}"
shift
ATTEMPTS="${GRADLE_ATTEMPTS:-3}"
DELAY="${GRADLE_RETRY_DELAY:-30}"

for attempt in $(seq 1 "$ATTEMPTS"); do
  echo "== gradle attempt ${attempt}/${ATTEMPTS}: ./gradlew $*"
  if ./gradlew "$@" --stacktrace 2>&1 | tee "$LOG"; then
    exit 0
  fi
  if [ "$attempt" -lt "$ATTEMPTS" ]; then
    echo "::warning::gradle failed (attempt ${attempt}/${ATTEMPTS}); retrying in ${DELAY}s"
    sleep "$DELAY"
  fi
done

echo "gradle_retry: task failed after ${ATTEMPTS} attempts" >&2
exit 1
