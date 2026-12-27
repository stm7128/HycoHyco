"""Git で共有される開発文書の相対リンクと本体 Kotlin パッケージの EGM 配置を読み取り専用で検査する。"""

from __future__ import annotations

import posixpath
import re
import subprocess
import sys
from collections.abc import Iterator
from html import unescape
from pathlib import Path
from urllib.parse import unquote

ROOT = Path(__file__).resolve().parents[2]
KOTLIN_ROOT = "app/src/main/java/com/github/stm7128/hycohyco/"
REQUIRED = {
    "AGENTS.md", "README.md", "EGM.md", "doc/00_overview.md",
    "doc/AGENT_HANDOFF_TEMPLATE.md", "doc/NICO_API_REFERENCE.md",
    "doc/development/verification.md", "doc/development/design_system.md",
}
FENCE = re.compile(r"^ {0,3}(`{3,}|~{3,})")
INLINE = re.compile(r"(`+).*?\1")
# 本文のリンク・画像、参照形式の定義、README の HTML 画像とリンクを対象とする。
LINK = re.compile(
    r"""(?:\]\(\s*|^\s{0,3}\[[^\]]+\]:\s*)(?:<([^>]+)>|((?:[^\s()]+|\([^()]*\))+))"""
    r"""|<(?:img|a)\b[^>]*?\b(?:src|href)\s*=\s*["']([^"']+)["']""",
    re.IGNORECASE,
)


def tracked_files(root: Path) -> set[str]:
    def listed(option: str) -> set[str]:
        raw = subprocess.check_output(["git", "ls-files", "-z", option], cwd=root)
        return set(raw.decode("utf-8").split("\0")) - {""}

    # 未ステージの削除も検出する。無視対象・未追跡の資料はリンク先として認めない。
    return listed("--cached") - listed("--deleted")


def is_document(name: str) -> bool:
    return name in REQUIRED or name.endswith("/EGM.md") or (
        name.startswith(("doc/development/", "doc/flows/")) and name.endswith(".md")
    )


def prose(text: str) -> Iterator[tuple[int, str]]:
    fence = ""
    for number, line in enumerate(text.splitlines(), 1):
        if fence:
            closing = line.strip()
            if closing.startswith(fence) and not closing.strip(fence[0]):
                fence = ""
            continue
        match = FENCE.match(line)
        if match:
            fence = match[1]
        elif not line.startswith(("    ", "\t")):
            yield number, line


def link_targets(line: str) -> Iterator[str]:
    for match in LINK.finditer(INLINE.sub("", line)):
        value = unescape(next(part for part in match.groups() if part))
        if re.match(r"^(?:https?://|mailto:|tel:|data:|//)", value, re.IGNORECASE):
            continue
        target = unquote(re.split(r"[?#]", value, maxsplit=1)[0])
        if target:
            yield target


def kotlin_package_dirs(files: set[str]) -> set[str]:
    return {
        posixpath.dirname(name)
        for name in files
        if name.startswith(KOTLIN_ROOT) and name.endswith(".kt")
    }


def validate(files: set[str], documents: dict[str, str]) -> list[str]:
    errors = [f"{name} が Git 管理対象にありません" for name in sorted(REQUIRED - files)]
    directories = {"."}
    for file in files:
        parent = posixpath.dirname(file)
        while parent and parent not in directories:
            directories.add(parent)
            parent = posixpath.dirname(parent)

    for name, text in sorted(documents.items()):
        for number, line in prose(text):
            for target in link_targets(line):
                resolved = posixpath.normpath(posixpath.join(posixpath.dirname(name), target))
                if resolved not in files and resolved not in directories:
                    errors.append(
                        f"{name}:{number} リンク先がありません。大文字小文字と追跡状態を確認してください "
                        f"({target})"
                    )

    for package_dir in sorted(kotlin_package_dirs(files)):
        egm_path = posixpath.join(package_dir, "EGM.md")
        if egm_path not in files:
            errors.append(f"{egm_path} がありません（{package_dir} に本体 Kotlin ソースがあります）")
    return errors


def main() -> int:
    try:
        files = tracked_files(ROOT)
        documents = {
            name: (ROOT / name).read_text(encoding="utf-8-sig")
            for name in files if is_document(name)
        }
        errors = validate(files, documents)
    except (OSError, UnicodeError, subprocess.CalledProcessError) as exc:
        print(f"文書検査の入力を読み込めませんでした ({exc})", file=sys.stderr)
        return 1
    for message in errors:
        print(message, file=sys.stderr)
    pkg_count = len(kotlin_package_dirs(files))
    print(f"開発文書 {len(documents)} 件、EGM 対象パッケージ {pkg_count} 件、問題 {len(errors)} 件")
    return int(bool(errors))


if __name__ == "__main__":
    sys.exit(main())
