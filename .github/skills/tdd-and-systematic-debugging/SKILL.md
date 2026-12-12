---
name: tdd-and-systematic-debugging
description: Test-first workflow and root-cause debugging for GitHub Actions CI failures - reproduce first, bisect second, minimal fixes, and log-driven diagnosis of Gradle, Go, R8, and native build problems. Use for any bug fix or red CI job.
---

# TDD & Systematic Debugging — Teldrive Native

## Test-first (red → green → refactor)

1. Reproduce the bug in the smallest possible test (unit > integration > UI).
2. Commit/keep the failing test visible while fixing.
3. Fix the **root cause**, not the symptom; keep the diff minimal.
4. Run the focused test, then the full affected suite before moving on.

Never fix a CI failure by deleting/disabling the test or loosening an assertion unless
the test itself is proven wrong (and then say so in the commit message).

## Debugging GitHub Actions (log-driven, no guessing)

1. Reproduce the failing step's command mentally against the log text — the answer is
   almost always in the first error, not the last lines.
2. Classification cheatsheet:
   - **Gradle/AGP**: read the *first* `FAILURE:` / `Could not …` line; check version
     catalog alignment (AGP ↔ Gradle ↔ Kotlin ↔ KSP) before touching code.
   - **Kotlin compile**: fix every `error:` line, warnings don't fail the build.
   - **R8**: missing class = keep-rule problem; add `-keep`/`@Keep`, never
     `-dontwarn` blindly.
   - **Go**: `go.sum` drift → `go mod tidy` in CI step before build; cross-compile
     failures → check `CGO_ENABLED=0 GOOS=linux GOARCH=arm64` constraints.
   - **Native (aria2/FFmpeg)**: verify SHA256 pins, NDK toolchain paths, and cache
     keys; a corrupted cache is fixed by bumping the cache key suffix.
3. Bisect with purposeful probes: add the smallest CI-only diagnostic that distinguishes
   the two leading hypotheses (e.g. `file`/`readelf` output), not sprawling `echo` spam.
4. Push the fix to the PR branch; watch the re-run; repeat until green. Record the root
   cause in the commit message (`fix(ci): … because …`).

## Minimal-fix discipline

- One logical fix per commit; no opportunistic refactors inside a bug fix.
- If the fix needs a refactor, land the refactor first (green), then the fix.
- Keep secrets out of logs; print fingerprints/lengths, never values.
