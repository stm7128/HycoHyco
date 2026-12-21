#!/usr/bin/env python3
"""CI 失敗要約レポート向けの安全な文字列・パス・識別子サニタイズ処理。

日本語テスト名を識別可能な範囲で許可しつつ、制御文字・方向制御文字・
Markdown/HTML/シェル注入文字・URL・絶対パス・機密らしい文字列を確実に除去する。
"""

from __future__ import annotations

import hashlib
from pathlib import Path
import re
import unicodedata

MAX_TOKEN_LEN = 160
MAX_TEST_NAME_LEN = 160
DIGEST_LEN = 12
SHORT_DIGEST_LEN = 8

SAFE_ASCII_TOKEN_RE = re.compile(r"^[A-Za-z0-9_.$ -]{1,160}$")
SAFE_REL_PATH_RE = re.compile(r"^[A-Za-z0-9_./-]{1,200}$")
SAFE_STATUS_RE = re.compile(r"^[a-z_-]{1,32}$")
SAFE_ID_RE = re.compile(r"^[A-Za-z0-9_.-]{1,80}$")

# 許可する限定的な ASCII 区切り・記号（Markdown/HTML/シェル制御文字は含めない）。
SAFE_ASCII_TEST_CHARS = frozenset(" _.$+-")
# 許可する限定的な日本語・全角記号。
SAFE_JP_PUNCT_CHARS = frozenset("ー・（）「」『』【】、。〜～→←↔±×÷＆＝＋：；／，．！？　")

SECRET_LIKE_RE = re.compile(
    r"(?i)("
    r"cookie|user_session|token|secret|password|passwd|keystore|"
    r"bearer|authorization|api[_-]?key|client[_-]?secret|private[_-]?key|"
    r"signature|credential|-----begin|ghp_|github_pat_|akia[0-9a-z]{16}"
    r")"
)
URL_LIKE_RE = re.compile(r"(?i)(https?://|ftp://|file://|www\.|\?[a-z0-9_.-]+=)")
ABS_PATH_LIKE_RE = re.compile(
    r"(?i)(?:[a-z]:[\\/]|/(?:home|users|root|etc|var|tmp|mnt|proc|opt|srv|private)/)"
)
PARAM_SUFFIX_RE = re.compile(r"^([^\[\]()]+)\s*[\[(].*[\])]$")


def stable_digest(value: str, length: int = DIGEST_LEN) -> str:
    """プロセス間で変動しない SHA-256 由来の短縮識別子を返す。"""
    return hashlib.sha256(value.encode("utf-8", errors="replace")).hexdigest()[:length]


def _is_forbidden_unicode(ch: str) -> bool:
    return unicodedata.category(ch) in {"Cc", "Cf", "Zl", "Zp", "Cs"}


def _is_allowed_test_char(ch: str) -> bool:
    code = ord(ch)
    if code < 128:
        return ch.isalnum() or ch in SAFE_ASCII_TEST_CHARS
    if _is_forbidden_unicode(ch):
        return False
    return (
        0x3040 <= code <= 0x309F  # ひらがな
        or 0x30A0 <= code <= 0x30FF  # カタカナ
        or 0x3400 <= code <= 0x4DBF  # CJK 統合漢字拡張 A
        or 0x4E00 <= code <= 0x9FFF  # CJK 統合漢字
        or ch in SAFE_JP_PUNCT_CHARS
    )


def _contains_sensitive_or_unsafe_pattern(text: str) -> bool:
    if any(_is_forbidden_unicode(ch) for ch in text):
        return True
    if SECRET_LIKE_RE.search(text):
        return True
    if URL_LIKE_RE.search(text):
        return True
    if ABS_PATH_LIKE_RE.search(text):
        return True
    return False


def _truncate_with_digest(safe_text: str, raw_source: str, max_len: int) -> str:
    if len(safe_text) <= max_len:
        return safe_text
    suffix = f"...-{stable_digest(raw_source, SHORT_DIGEST_LEN)}"
    keep = max(1, max_len - len(suffix))
    return safe_text[:keep].rstrip() + suffix


def sanitize_test_name(
    value: str | None,
    fallback_prefix: str = "redacted-test",
    empty_fallback: str = "unknown-test",
    max_len: int = MAX_TEST_NAME_LEN,
) -> str:
    """テスト名・クラス名を日本語許可文字のみに制限し、危険時は安定 ID へ縮退する。"""
    if not value:
        return empty_fallback
    cleaned = value.strip()
    if not cleaned:
        return empty_fallback
    if _contains_sensitive_or_unsafe_pattern(cleaned):
        return f"{fallback_prefix}-{stable_digest(cleaned)}"

    # パラメータ化テストの実行時引数部分は伏せ、固定識別子と安定ハッシュのみ残す。
    param_match = PARAM_SUFFIX_RE.match(cleaned)
    if param_match is not None:
        base = param_match.group(1).strip()
        if base and all(_is_allowed_test_char(ch) for ch in base):
            tag = f"[param-{stable_digest(cleaned, SHORT_DIGEST_LEN)}]"
            keep = max(1, max_len - len(tag))
            return base[:keep].rstrip() + tag
        return f"{fallback_prefix}-{stable_digest(cleaned)}"

    if not all(_is_allowed_test_char(ch) for ch in cleaned):
        return f"{fallback_prefix}-{stable_digest(cleaned)}"

    return _truncate_with_digest(cleaned, cleaned, max_len)


def sanitize_token(
    value: str | None,
    fallback: str = "redacted",
    max_len: int = MAX_TOKEN_LEN,
) -> str:
    """ワークフロー名・ステップ名等の ASCII 識別子を許可文字のみに制限する。"""
    if not value:
        return fallback
    cleaned = value.strip()
    if not cleaned or len(cleaned) > max_len or _contains_sensitive_or_unsafe_pattern(cleaned):
        return fallback
    if not SAFE_ASCII_TOKEN_RE.match(cleaned):
        return fallback
    return cleaned


def sanitize_relative_path(raw_path: str | None, repo_root: Path) -> str:
    """絶対パスや親ディレクトリ参照を除去し、リポジトリ相対パスのみ返す。"""
    if not raw_path:
        return "unknown"
    normalized = raw_path.strip().replace("\\", "/")
    if any(_is_forbidden_unicode(ch) for ch in normalized):
        return "redacted-path"
    root_posix = repo_root.resolve().as_posix().rstrip("/")
    if normalized.startswith(root_posix + "/"):
        normalized = normalized[len(root_posix) + 1 :]
    elif ":" in normalized or normalized.startswith("/") or normalized.startswith("~"):
        marker = "/app/"
        if marker in normalized:
            normalized = "app/" + normalized.split(marker, 1)[1]
        elif "/gradle/" in normalized:
            normalized = "gradle/" + normalized.split("/gradle/", 1)[1]
        else:
            return "external-or-redacted-path"
    while normalized.startswith("./"):
        normalized = normalized[2:]
    if ".." in Path(normalized).parts or SECRET_LIKE_RE.search(normalized):
        return "redacted-path"
    if not SAFE_REL_PATH_RE.match(normalized):
        return "redacted-path"
    return normalized


def sanitize_status(value: str | None) -> str:
    if not value:
        return "unknown"
    lowered = value.strip().lower()
    return lowered if SAFE_STATUS_RE.match(lowered) else "unknown"


def sanitize_issue_id(raw_id: str | None) -> str:
    cleaned = (raw_id or "").strip()
    if SAFE_ID_RE.match(cleaned) and not _contains_sensitive_or_unsafe_pattern(cleaned):
        return cleaned
    return "redacted-id"


def format_markdown_code(value: str) -> str:
    """Markdown のインラインコードとして安全に出力する（改行・バッククォート除去）。"""
    safe = value.replace("\r", " ").replace("\n", " ").replace("`", "")
    return f"`{safe}`"
