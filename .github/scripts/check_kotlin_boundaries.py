#!/usr/bin/env python3
"""HycoHyco の Kotlin 300 行制限およびレイヤー境界の静的検査スクリプト。

検査対象:
- 300 行制限: Git 管理下の app/src 配下の全 .kt ファイル（main / debug / release / test / androidTest 等）
- レイヤー境界: app/src/main/java/com/github/stm7128/hycohyco 配下
  - data -> ui / androidx.compose
  - domain -> data / ui / android.* / androidx.*
  - ui/designsystem -> 機能側 UI（ui/designsystem 以外の ui.*）

注意・限界:
- 本検査は Python ベースの字句除去（コメント・文字列除外）＋正規表現検査である。
- 別ファイルの typealias 経由の参照、ワイルドカード import 後のシンボル解決、リフレクション、
  外部ライブラリ推移依存は検出できない。完全な型解決検査は Kotlin コンパイラ基盤の責務となる。
"""

from __future__ import annotations

import argparse
from dataclasses import dataclass
from pathlib import Path
import re
import subprocess
import sys

SCRIPT_DIR = Path(__file__).resolve().parent
if str(SCRIPT_DIR) not in sys.path:
    sys.path.insert(0, str(SCRIPT_DIR))

from check_designsystem_quarantine import IMPORT_RE, strip_comments_and_strings  # noqa: E402

MAX_LINES = 300
APP_SRC_PREFIX = "app/src/"
MAIN_PKG_PREFIX = "app/src/main/java/com/github/stm7128/hycohyco/"
BASE_PKG = "com.github.stm7128.hycohyco"

# 既存違反がある場合のみ、相対パス -> (現在の上限行数, 理由) を限定登録する。
LINE_COUNT_BASELINE: dict[str, tuple[int, str]] = {}
# domain の Android 依存例外（現行 0 件）。
DOMAIN_ANDROID_ALLOWLIST: frozenset[str] = frozenset()

PACKAGE_RE = re.compile(r"^\s*package\s+[A-Za-z_][A-Za-z0-9_.]*\s*;?\s*$")
NEWLINE_SPLIT_RE = re.compile(r"\r\n|\n|\r")

INLINE_DATA_TO_UI_RE = re.compile(rf"\b{re.escape(BASE_PKG)}\.ui(?:\.|\b)")
INLINE_DATA_TO_COMPOSE_RE = re.compile(r"\bandroidx\.compose\.")
INLINE_DOMAIN_TO_DATA_OR_UI_RE = re.compile(rf"\b{re.escape(BASE_PKG)}\.(?:data|ui)(?:\.|\b)")
INLINE_DOMAIN_TO_ANDROID_RE = re.compile(r"\b(?:android|androidx)\.")
INLINE_DESIGNSYSTEM_TO_FEATURE_UI_RE = re.compile(
    rf"\b{re.escape(BASE_PKG)}\.ui\.(?!designsystem(?:\.|\b))[A-Za-z_][A-Za-z0-9_.]*"
)


@dataclass(frozen=True)
class BoundaryViolation:
    file_path: str
    line: int
    rule: str
    message: str

    def format(self) -> str:
        return f"ERROR: {self.file_path}:{self.line}: [{self.rule}] {self.message}"


def count_lines(text: str) -> int:
    """LF・CRLF・CR・末尾改行有無・空ファイルを一貫して行集計する。"""
    if not text:
        return 0
    if text.endswith("\r\n"):
        text = text[:-2]
    elif text.endswith(("\n", "\r")):
        text = text[:-1]
    return len(NEWLINE_SPLIT_RE.split(text))


def tracked_kotlin_files(repo_root: Path) -> list[str]:
    """Git 管理下（未削除）の app/src 配下 .kt ファイルを POSIX 相対パスで返す。"""
    def listed(option: str) -> set[str]:
        raw = subprocess.check_output(
            ["git", "ls-files", "-z", option, "--", APP_SRC_PREFIX],
            cwd=repo_root,
        )
        return set(raw.decode("utf-8").split("\0")) - {""}

    files = listed("--cached") - listed("--deleted")
    return sorted(f.replace("\\", "/") for f in files if f.endswith(".kt"))


def _check_import(rel_pkg: str, lineno: int, fqn: str, display_path: str) -> list[BoundaryViolation]:
    issues: list[BoundaryViolation] = []
    if rel_pkg.startswith("data/"):
        if fqn == f"{BASE_PKG}.ui" or fqn.startswith(f"{BASE_PKG}.ui."):
            issues.append(BoundaryViolation(display_path, lineno, "DATA_TO_UI", f"data から ui への禁止 import ({fqn})"))
        if fqn.startswith("androidx.compose."):
            issues.append(BoundaryViolation(display_path, lineno, "DATA_TO_COMPOSE", f"data から Compose への禁止 import ({fqn})"))
    elif rel_pkg.startswith("domain/"):
        if fqn == f"{BASE_PKG}.data" or fqn.startswith(f"{BASE_PKG}.data."):
            issues.append(BoundaryViolation(display_path, lineno, "DOMAIN_TO_DATA", f"domain から data への禁止 import ({fqn})"))
        if fqn == f"{BASE_PKG}.ui" or fqn.startswith(f"{BASE_PKG}.ui."):
            issues.append(BoundaryViolation(display_path, lineno, "DOMAIN_TO_UI", f"domain から ui への禁止 import ({fqn})"))
        if (
            display_path not in DOMAIN_ANDROID_ALLOWLIST
            and (fqn.startswith("android.") or fqn.startswith("androidx."))
        ):
            issues.append(BoundaryViolation(display_path, lineno, "DOMAIN_TO_ANDROID", f"domain から Android SDK への禁止 import ({fqn})"))
    elif rel_pkg.startswith("ui/designsystem/"):
        if fqn.startswith(f"{BASE_PKG}.ui.") and not (
            fqn == f"{BASE_PKG}.ui.designsystem" or fqn.startswith(f"{BASE_PKG}.ui.designsystem.")
        ):
            issues.append(
                BoundaryViolation(display_path, lineno, "DESIGNSYSTEM_TO_FEATURE_UI", f"ui/designsystem から機能側 UI への禁止 import ({fqn})")
            )
    return issues


def _check_inline(rel_pkg: str, lineno: int, line: str, display_path: str) -> list[BoundaryViolation]:
    issues: list[BoundaryViolation] = []
    if rel_pkg.startswith("data/"):
        if INLINE_DATA_TO_UI_RE.search(line):
            issues.append(BoundaryViolation(display_path, lineno, "DATA_TO_UI", "data から ui への完全修飾参照"))
        if INLINE_DATA_TO_COMPOSE_RE.search(line):
            issues.append(BoundaryViolation(display_path, lineno, "DATA_TO_COMPOSE", "data から Compose への完全修飾参照"))
    elif rel_pkg.startswith("domain/"):
        if INLINE_DOMAIN_TO_DATA_OR_UI_RE.search(line):
            rule = "DOMAIN_TO_DATA" if f"{BASE_PKG}.data" in line else "DOMAIN_TO_UI"
            issues.append(BoundaryViolation(display_path, lineno, rule, "domain から data/ui への完全修飾参照"))
        if display_path not in DOMAIN_ANDROID_ALLOWLIST and INLINE_DOMAIN_TO_ANDROID_RE.search(line):
            issues.append(BoundaryViolation(display_path, lineno, "DOMAIN_TO_ANDROID", "domain から Android SDK への完全修飾参照"))
    elif rel_pkg.startswith("ui/designsystem/"):
        if INLINE_DESIGNSYSTEM_TO_FEATURE_UI_RE.search(line):
            issues.append(
                BoundaryViolation(display_path, lineno, "DESIGNSYSTEM_TO_FEATURE_UI", "ui/designsystem から機能側 UI への完全修飾参照")
            )
    return issues


def inspect_kotlin_source(
    display_path: str,
    raw_text: str,
    line_baseline: dict[str, tuple[int, str]] | None = None,
) -> list[BoundaryViolation]:
    """単一 Kotlin ソースの行数制限とレイヤー境界を検査する。"""
    normalized_path = display_path.replace("\\", "/")
    baseline = LINE_COUNT_BASELINE if line_baseline is None else line_baseline
    violations: list[BoundaryViolation] = []

    line_total = count_lines(raw_text)
    if normalized_path in baseline:
        limit, reason = baseline[normalized_path]
        if line_total > limit:
            violations.append(
                BoundaryViolation(
                    normalized_path,
                    line_total,
                    "LINE_LIMIT_REGRESSED",
                    f"行数上限悪化: {line_total} 行 > 基準上限 {limit} 行（理由: {reason}）",
                )
            )
    elif line_total > MAX_LINES:
        violations.append(
            BoundaryViolation(
                normalized_path,
                line_total,
                "LINE_LIMIT_EXCEEDED",
                f"300 行制限超過: {line_total} 行（上限 {MAX_LINES} 行）",
            )
        )

    if not normalized_path.startswith(MAIN_PKG_PREFIX):
        return violations

    rel_pkg = normalized_path[len(MAIN_PKG_PREFIX) :]
    if not rel_pkg.startswith(("data/", "domain/", "ui/designsystem/")):
        return violations

    cleaned = strip_comments_and_strings(raw_text)
    for lineno, line in enumerate(NEWLINE_SPLIT_RE.split(cleaned), start=1):
        if PACKAGE_RE.match(line):
            continue
        m_import = IMPORT_RE.match(line)
        if m_import:
            violations.extend(_check_import(rel_pkg, lineno, m_import.group(1), normalized_path))
            continue
        violations.extend(_check_inline(rel_pkg, lineno, line, normalized_path))
    return violations


def run_checks(repo_root: Path, files: list[str] | None = None) -> tuple[int, list[BoundaryViolation]]:
    target_files = tracked_kotlin_files(repo_root) if files is None else [f.replace("\\", "/") for f in files]
    all_violations: list[BoundaryViolation] = []
    for rel_path in target_files:
        text = (repo_root / rel_path).read_text(encoding="utf-8-sig")
        all_violations.extend(inspect_kotlin_source(rel_path, text))
    return len(target_files), all_violations


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="HycoHyco Kotlin 300 行制限・レイヤー境界検査")
    parser.add_argument("--root", type=Path, default=Path("."), help="リポジトリルート")
    args = parser.parse_args(argv)

    try:
        checked, violations = run_checks(args.root)
    except (OSError, UnicodeError, subprocess.CalledProcessError) as exc:
        print(f"ERROR: Kotlin 境界検査の入力を読み込めませんでした ({exc})", file=sys.stderr)
        return 1

    print(
        f"[Kotlin Boundary Check] files={checked}, baseline_exceptions={len(LINE_COUNT_BASELINE)}, "
        f"domain_android_allowlist={len(DOMAIN_ANDROID_ALLOWLIST)}, violations={len(violations)}"
    )
    for v in violations:
        print(v.format())
    return 1 if violations else 0


if __name__ == "__main__":
    sys.exit(main())
