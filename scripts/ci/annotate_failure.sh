#!/usr/bin/env bash
# Fold a build/test log into ONE GitHub annotation.
#
# GitHub caps annotations per CI step at 10, so a Gradle failure with 80 hits
# would otherwise lose most of the evidence. This script greps the useful lines,
# collapses newlines into %0A and emits a single ::error:: with the title.
#
# Usage: annotate_failure.sh <logfile> <title>
# Exit: 0 always (it only reports; the caller owns the failure code).
set -uo pipefail

log="${1:?usage: annotate_failure.sh <logfile> <title>}"
title="${2:?usage: annotate_failure.sh <logfile> <title>}"

hits="$(grep -nE "^(e: |error: )|Unresolved reference|Type mismatch|FAILED|Caused by:|\.kt:[0-9]+|Exception" \
  "$log" | head -80 || true)"
if [ -z "$hits" ]; then
  hits="$(tail -40 "$log" || true)"
fi

escaped="$(printf '%s\n' "$hits" | cut -c1-500 | awk '{printf "%s%%0A", $0}')"
echo "::group::${title} failures"
echo "::error title=${title} failures::${escaped}"
echo "::endgroup::"
