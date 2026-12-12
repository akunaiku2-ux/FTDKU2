#!/usr/bin/env python3
"""Repository audit scanner.

Purpose: give the project an objective, repeatable picture of code health for the
code the project *owns* (the Android client, the Android-only Go patches, build
scripts, CI and docs). Vendored upstream teldrive code and generated code are
excluded by design — see `docs/code-audit/ORIENTATION.md`.

The scanner only reads files. It never edits anything, so it is safe to run in CI
on every audit pass, and its JSON output doubles as the ratchet baseline.

Usage:
    python3 scripts/audit/audit_scan.py                 # human summary
    python3 scripts/audit/audit_scan.py --json out.json  # machine-readable
    python3 scripts/audit/audit_scan.py --ratchet scripts/audit/baseline.json

Exit codes: 0 = ok, 1 = ratchet regression, 2 = usage/IO problem.
"""

from __future__ import annotations

import argparse
import json
import re
import sys
from dataclasses import dataclass, field
from pathlib import Path

REPO = Path(__file__).resolve().parents[2]

# --- scope -------------------------------------------------------------------
# Owned by this project (safe to change in an audit PR).
OWNED_PREFIXES = (
    "android/app/src/",
    "internal/androidmode/",
    "internal/app/android_routes",
    "internal/app/android_botcheck",
    "cmd/teldrive/android.go",
    "scripts/",
    ".github/workflows/",
    ".github/actions/",
    ".agents/",
    "docs/code-audit/",
    "docs/teldrive-native.md",
)
OWNED_FILES = ("AGENTS.md", "README.md", "THIRD_PARTY_NOTICES.md")

# Generated, vendored or third-party: reported as context, never scanned.
EXCLUDED_PREFIXES = (
    "internal/db/sqlcgen/",
    "internal/api/gen/",
    "ui/",
    "typespec/",
    "docs/bun.lock",
    "android/app/schemas/",
)

CODE_EXTENSIONS = {".kt", ".kts", ".go", ".sh", ".py", ".toml", ".yml", ".yaml", ".xml"}
COMMENT_PREFIXES = ("//", "#", "*", "/*", "*/", "<!--", "--")

DECISION_TOKENS = (
    " if ", " else if ", "&&", "||", " when ", " case ", " catch ", "?:", "for ", "while ",
)

CODE_LIKE = re.compile(
    r"^\s*(val|var|fun|class|object|return|import|if|for|while|when|try|catch|"
    r"private|internal|public|suspend|override|prompt|const|let|await|"
    r"[A-Za-z_][\w.]*\(.*\)\s*[;{]?|"
    r"[A-Za-z_][\w.]*\s*=\s*[^=].*|"
    r"[{}])\s*$"
)

TODO_RE = re.compile(r"\b(TODO|FIXME|XXX|HACK)\b")
DEBUG_RE = re.compile(r"\b(println|printStackTrace|System\.out\.print|Log\.[dviw]\(|fmt\.Print|console\.log)\b")


@dataclass
class Finding:
    category: str
    path: str
    line: int
    detail: str
    confidence: str = "B"  # A = proven unused/mechanical, B = likely, C = unknown
    evidence: str = ""


@dataclass
class Metrics:
    files: int = 0
    code_lines: int = 0
    comment_lines: int = 0
    functions: int = 0
    max_function_lines: int = 0
    max_function_where: str = ""
    complexity_total: int = 0
    complexity_max: int = 0
    complexity_where: str = ""
    todo: int = 0
    debug_logs: int = 0
    commented_code_blocks: int = 0
    unused_imports: int = 0
    unused_private_members: int = 0
    duplicate_blocks: int = 0
    duplicate_lines: int = 0
    by_ext: dict[str, int] = field(default_factory=dict)


def is_owned(rel: str) -> bool:
    if rel in OWNED_FILES:
        return True
    if rel.startswith(EXCLUDED_PREFIXES):
        return False
    return rel.startswith(OWNED_PREFIXES)


def owned_files() -> list[Path]:
    out = []
    for path in REPO.rglob("*"):
        if not path.is_file():
            continue
        rel = path.relative_to(REPO).as_posix()
        if is_owned(rel) and path.suffix in CODE_EXTENSIONS:
            out.append(path)
    return sorted(out)


def strip_trailing_comment(line: str) -> str:
    # Cheap: only used for length/complexity heuristics, not correctness.
    for marker in ("//", " #", "--"):
        idx = line.find(marker)
        if idx > 0:
            return line[:idx]
    return line


def scan_functions(rel: str, lines: list[str]) -> tuple[int, int, str, int, str]:
    """Very small brace-matching scanner for Kotlin `fun` and Go `func`."""
    count = 0
    max_lines = 0
    max_where = ""
    max_ccn = 0
    max_ccn_where = ""
    i = 0
    while i < len(lines):
        line = lines[i]
        if re.match(r"\s*(private |internal |public |override |suspend |open |operator |inline |@\w+\s*)*fun\s+\w+", line) or re.match(
            r"func\s+(\([^)]*\)\s*)?\w+", line
        ):
            start = i
            depth = 0
            saw_brace = False
            body_lines: list[str] = []
            while i < len(lines):
                body_lines.append(lines[i])
                depth += lines[i].count("{") - lines[i].count("}")
                if "{" in lines[i]:
                    saw_brace = True
                if saw_brace and depth <= 0:
                    break
                if not saw_brace and lines[i].rstrip().endswith("=") is False and "=" in lines[i] and i > start:
                    break
                i += 1
            length = len(body_lines)
            ccn = 1
            for body_line in body_lines:
                cleaned = strip_trailing_comment(body_line)
                for token in DECISION_TOKENS:
                    ccn += cleaned.count(token)
            count += 1
            if length > max_lines:
                max_lines, max_where = length, f"{rel}:{start + 1}"
            if ccn > max_ccn:
                max_ccn, max_ccn_where = ccn, f"{rel}:{start + 1}"
        i += 1
    return count, max_lines, max_where, max_ccn, max_ccn_where


def scan_file(path: Path, metrics: Metrics, findings: list[Finding]) -> None:
    rel = path.relative_to(REPO).as_posix()
    try:
        text = path.read_text(encoding="utf-8", errors="replace")
    except OSError:
        return
    lines = text.splitlines()
    metrics.files += 1
    metrics.by_ext[path.suffix] = metrics.by_ext.get(path.suffix, 0) + 1

    for idx, line in enumerate(lines, start=1):
        stripped = line.strip()
        if not stripped:
            continue
        if stripped.startswith(COMMENT_PREFIXES):
            metrics.comment_lines += 1
            if TODO_RE.search(stripped):
                metrics.todo += 1
                findings.append(
                    Finding("todo", rel, idx, stripped[:120], "B", "TODO/FIXME marker in owned code")
                )
                continue
            # Commented-out code: comment whose payload looks like source, twice in a row.
            payload = stripped.lstrip("/#*-<! ").strip()
            if payload and CODE_LIKE.match(payload):
                prev_idx = idx - 2
                prev_payload = ""
                if prev_idx >= 0:
                    prev_stripped = lines[prev_idx].strip()
                    if prev_stripped.startswith(COMMENT_PREFIXES):
                        prev_payload = prev_stripped.lstrip("/#*-<! ").strip()
                if prev_payload and CODE_LIKE.match(prev_payload):
                    metrics.commented_code_blocks += 1
                    findings.append(
                        Finding(
                            "commented-out-code",
                            rel,
                            idx,
                            payload[:120],
                            "A",
                            "multi-line commented-out source (git history keeps it)",
                        )
                    )
            continue
        metrics.code_lines += 1
        if DEBUG_RE.search(line) and path.suffix in {".kt", ".go", ".kts"}:
            metrics.debug_logs += 1
            findings.append(Finding("debug-log", rel, idx, stripped[:120], "B", "debug output in owned source"))

    metrics.functions += 0  # filled by caller
    if path.suffix == ".kt":
        check_unused_imports(rel, lines, metrics, findings)
        check_unused_private(rel, lines, text, metrics, findings)


IMPORT_RE = re.compile(r"^import\s+([\w.]+)(?:\s+as\s+(\w+))?$")

# `by remember { ... }` compiles to getValue/setValue calls that never appear as
# text, so these imports are used without being mentioned. Removing them breaks
# the build — the scanner must not report them.
IMPLICIT_IMPORT_NAMES = frozenset({"getValue", "setValue", "provideDelegate", "invoke"})


def check_unused_imports(rel: str, lines: list[str], metrics: Metrics, findings: list[Finding]) -> None:
    imports = []
    for idx, line in enumerate(lines, start=1):
        m = IMPORT_RE.match(line.strip())
        if m:
            imports.append((idx, m.group(1), m.group(2)))
    body = "\n".join(line for line in lines if not line.strip().startswith("import "))
    for idx, fq, alias in imports:
        simple = alias or fq.rsplit(".", 1)[-1]
        if simple in {"*", "get", "set"} or simple in IMPLICIT_IMPORT_NAMES:
            continue
        if not re.search(rf"\b{re.escape(simple)}\b", body):
            metrics.unused_imports += 1
            findings.append(
                Finding("unused-import", rel, idx, f"import {fq}", "A", "simple name never used in file body")
            )


PRIVATE_RE = re.compile(r"^\s*private\s+(?:suspend\s+|inline\s+|const\s+)*fun\s+(\w+)|^\s*private\s+val\s+(\w+)|^\s*private\s+class\s+(\w+)")


def check_unused_private(rel: str, lines: list[str], text: str, metrics: Metrics, findings: list[Finding]) -> None:
    for idx, line in enumerate(lines, start=1):
        m = PRIVATE_RE.match(line)
        if not m:
            continue
        name = m.group(1) or m.group(2) or m.group(3)
        if not name:
            continue
        uses = len(re.findall(rf"\b{re.escape(name)}\b", text))
        if uses <= 1:
            metrics.unused_private_members += 1
            findings.append(
                Finding("unused-private", rel, idx, f"{name}", "A", "declared once, referenced nowhere else")
            )


def normalized(line: str) -> str:
    return re.sub(r"\s+", " ", strip_trailing_comment(line)).strip()


def scan_duplicates(files: list[Path], findings: list[Finding]) -> tuple[int, int]:
    window = 8
    index: dict[str, list[tuple[str, int]]] = {}
    for path in files:
        rel = path.relative_to(REPO).as_posix()
        try:
            lines = [normalized(l) for l in path.read_text(encoding="utf-8", errors="replace").splitlines()]
        except OSError:
            continue
        lines = [l for l in lines if l]
        for i in range(len(lines) - window + 1):
            chunk = lines[i : i + window]
            if all(c.startswith("import ") for c in chunk):
                continue
            if not any("{" in c or "(" in c for c in chunk):
                continue
            block = "\n".join(lines[i : i + window])
            index.setdefault(block, []).append((rel, i + 1))
    seen: set[tuple[str, int]] = set()
    blocks = 0
    dup_lines = 0
    for block, places in index.items():
        if len(places) < 2:
            continue
        first = places[0]
        for other in places[1:]:
            key = (other[0], other[1])
            if key in seen or other[0] == first[0]:
                continue
            seen.add(key)
            blocks += 1
            dup_lines += window
            findings.append(
                Finding(
                    "duplicate-block",
                    other[0],
                    other[1],
                    f"{window}-line block also at {first[0]}:{first[1]}",
                    "B",
                    "normalized line window appears twice",
                )
            )
    return blocks, dup_lines


def scan_callable_metrics(files: list[Path], metrics: Metrics) -> None:
    for path in files:
        if path.suffix not in {".kt", ".go"}:
            continue
        rel = path.relative_to(REPO).as_posix()
        try:
            lines = path.read_text(encoding="utf-8", errors="replace").splitlines()
        except OSError:
            continue
        count, max_lines, max_where, max_ccn, max_ccn_where = scan_functions(rel, lines)
        metrics.functions += count
        metrics.complexity_total += max_ccn if count else 0
        if max_lines > metrics.max_function_lines:
            metrics.max_function_lines, metrics.max_function_where = max_lines, max_where
        if max_ccn > metrics.complexity_max:
            metrics.complexity_max, metrics.complexity_where = max_ccn, max_ccn_where


def scan_unused_resources(findings: list[Finding]) -> int:
    res = REPO / "android/app/src/main/res/values/strings.xml"
    if not res.exists():
        return 0
    names = re.findall(r'<string name="(\w+)"', res.read_text(encoding="utf-8"))
    corpus = []
    for path in REPO.rglob("*"):
        if not path.is_file() or path.suffix not in {".kt", ".xml", ".kts"}:
            continue
        rel = path.relative_to(REPO).as_posix()
        if rel.startswith(("build/", "android/app/build/")):
            continue
        try:
            corpus.append(path.read_text(encoding="utf-8", errors="replace"))
        except OSError:
            continue
    blob = "\n".join(corpus)
    unused = 0
    for name in names:
        if f"@string/{name}" not in blob and f"R.string.{name}" not in blob:
            unused += 1
            findings.append(
                Finding("unused-resource", "android/app/src/main/res/values/strings.xml", 0, name, "A", "no reference found")
            )
    return unused


def scan_gradle_catalog(findings: list[Finding]) -> int:
    catalog = REPO / "android/gradle/libs.versions.toml"
    build = REPO / "android/app/build.gradle.kts"
    if not catalog.exists() or not build.exists():
        return 0
    aliases = []
    in_libraries = False
    for line in catalog.read_text(encoding="utf-8").splitlines():
        if line.strip().startswith("[libraries]"):
            in_libraries = True
            continue
        if line.strip().startswith("[") and in_libraries:
            in_libraries = False
        if in_libraries and "=" in line and not line.strip().startswith("#"):
            alias = line.split("=", 1)[0].strip()
            if alias:
                aliases.append(alias)
    body = build.read_text(encoding="utf-8")
    unused = 0
    for alias in aliases:
        dotted = "libs." + alias.replace("-", ".")
        if dotted not in body:
            unused += 1
            findings.append(
                Finding("unused-dependency-alias", "android/gradle/libs.versions.toml", 0, alias, "B", "alias not referenced by :app")
            )
    return unused


def collect() -> tuple[Metrics, list[Finding]]:
    metrics = Metrics()
    findings: list[Finding] = []
    files = owned_files()
    for path in files:
        scan_file(path, metrics, findings)
    scan_callable_metrics(files, metrics)
    blocks, dup_lines = scan_duplicates(files, findings)
    metrics.duplicate_blocks = blocks
    metrics.duplicate_lines = dup_lines
    scan_unused_resources(findings)
    scan_gradle_catalog(findings)
    findings.sort(key=lambda f: (f.category, f.path, f.line))
    return metrics, findings


def summarize(metrics: Metrics, findings: list[Finding]) -> dict:
    counts: dict[str, int] = {}
    for f in findings:
        counts[f.category] = counts.get(f.category, 0) + 1
    return {
        "scope": {"owned_prefixes": list(OWNED_PREFIXES), "owned_files": list(OWNED_FILES), "excluded": list(EXCLUDED_PREFIXES)},
        "metrics": {
            "files": metrics.files,
            "code_lines": metrics.code_lines,
            "comment_lines": metrics.comment_lines,
            "functions": metrics.functions,
            "max_function_lines": metrics.max_function_lines,
            "max_function_where": metrics.max_function_where,
            "complexity_max": metrics.complexity_max,
            "complexity_where": metrics.complexity_where,
            "todo": metrics.todo,
            "debug_logs": metrics.debug_logs,
            "commented_code_blocks": metrics.commented_code_blocks,
            "unused_imports": metrics.unused_imports,
            "unused_private_members": metrics.unused_private_members,
            "duplicate_blocks": metrics.duplicate_blocks,
            "duplicate_lines": metrics.duplicate_lines,
            "by_extension": dict(sorted(metrics.by_ext.items())),
        },
        "finding_counts": dict(sorted(counts.items())),
        "findings": [f.__dict__ for f in findings],
    }


RATCHET_KEYS = (
    "todo",
    "debug_logs",
    "commented_code_blocks",
    "unused_imports",
    "unused_private_members",
    "duplicate_blocks",
)


def ratchet(current: dict, baseline_path: Path) -> int:
    if not baseline_path.exists():
        print(f"ratchet: baseline {baseline_path} missing — nothing to compare", file=sys.stderr)
        return 2
    baseline = json.loads(baseline_path.read_text())["metrics"]
    cur = current["metrics"]
    regressions = []
    for key in RATCHET_KEYS:
        before, after = baseline.get(key, 0), cur.get(key, 0)
        if after > before:
            regressions.append((key, before, after))
    if regressions:
        for key, before, after in regressions:
            print(f"RATCHET FAIL {key}: {before} -> {after}")
        return 1
    print("ratchet: no regressions against baseline")
    return 0


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--json", type=Path, help="write the full report as JSON")
    parser.add_argument("--ratchet", type=Path, help="compare against a baseline JSON and fail on regressions")
    args = parser.parse_args()

    metrics, findings = collect()
    report = summarize(metrics, findings)
    if args.json:
        args.json.write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")

    m = report["metrics"]
    print("== owned-code inventory")
    print(f"  files={m['files']} code_lines={m['code_lines']} comment_lines={m['comment_lines']} functions={m['functions']}")
    print(f"  longest function: {m['max_function_lines']} lines at {m['max_function_where'] or '-'}")
    print(f"  highest complexity: {m['complexity_max']} at {m['complexity_where'] or '-'}")
    print("== hygiene signals")
    for key in RATCHET_KEYS:
        print(f"  {key}: {m[key]}")
    print("== findings by category")
    for cat, count in report["finding_counts"].items():
        print(f"  {cat}: {count}")

    if args.ratchet:
        return ratchet(report, args.ratchet)
    return 0


if __name__ == "__main__":
    sys.exit(main())
