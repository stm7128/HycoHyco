"""R8 mapping.txt の圧縮・マニフェスト生成・ローカル整合性検証を行う。"""

from __future__ import annotations

import argparse
import gzip
import hashlib
import json
import os
from pathlib import Path
import re
import sys
import tempfile

PACKAGE = "com.github.stm7128.hycohyco"
MANIFEST_SCHEMA_VERSION = 1
TAG_RE = re.compile(r"^v\d+\.\d+\.\d+(?:-[0-9A-Za-z.-]+)?$")
COMMIT_RE = re.compile(r"^[0-9a-f]{40}$")
SHA256_RE = re.compile(r"^[0-9a-f]{64}$")
ASSET_PREFIX_BYTES = 12
CHUNK_SIZE = 1024 * 1024
REQUIRED_MANIFEST_KEYS = (
    "schemaVersion", "tag", "commit", "versionName", "versionCode",
    "apkSha256", "pgMapId", "mappingSha256", "r8Version",
    "mappingGzipSha256", "mappingGzipFile", "manifestFile",
    "mappingBytes", "mappingGzipBytes", "isPrerelease",
)


class MappingArchiveError(ValueError):
    """R8 mapping アーカイブの作成・検証で検出した不正や不整合。"""


def sha256_file(path: Path) -> tuple[str, int]:
    """ファイルの SHA-256（小文字 64 桁 hex）とバイト数を返す。"""
    digest = hashlib.sha256()
    total = 0
    with path.open("rb") as fh:
        while chunk := fh.read(CHUNK_SIZE):
            digest.update(chunk)
            total += len(chunk)
    return digest.hexdigest(), total


def parse_mapping_header(stream) -> dict[str, str]:
    """R8 mapping.txt 先頭コメント行から必須ヘッダ情報を抽出する。"""
    header: dict[str, str] = {}
    for raw_line in stream:
        line = (raw_line.decode("utf-8", errors="replace") if isinstance(raw_line, (bytes, bytearray)) else raw_line).strip()
        if not line:
            continue
        if not line.startswith("#"):
            break
        body = line[1:].strip()
        for key in ("compiler", "compiler_version", "pg_map_id", "pg_map_hash"):
            prefix = f"{key}:"
            if body.startswith(prefix):
                header[key] = body[len(prefix):].strip()
    if not header.get("pg_map_id"):
        raise MappingArchiveError("mapping.txt ヘッダに pg_map_id がありません")
    if not header.get("compiler_version"):
        raise MappingArchiveError("mapping.txt ヘッダに compiler_version がありません")
    return header


def _stream_digest_and_header(src, writer=None) -> tuple[dict[str, str], str, int]:
    """ストリームを転送しつつ SHA-256・バイト数・ヘッダ情報を一括抽出する。"""
    digest = hashlib.sha256()
    total = 0
    header_lines: list[bytes] = []
    in_header = True
    while chunk := src.read(CHUNK_SIZE):
        if in_header:
            for line in chunk.splitlines(keepends=True):
                stripped = line.strip()
                if not stripped:
                    continue
                if stripped.startswith(b"#"):
                    header_lines.append(line)
                else:
                    in_header = False
                    break
        digest.update(chunk)
        total += len(chunk)
        if writer is not None:
            writer.write(chunk)
    return parse_mapping_header(header_lines), digest.hexdigest(), total


def is_prerelease_tag(tag: str) -> bool:
    """SemVer タグ文字列がプレリリース表記かどうかを返す。"""
    if not TAG_RE.match(tag):
        raise MappingArchiveError(f"タグ形式が不正です: {tag}")
    return "-" in tag


def asset_filenames(tag: str, apk_sha256: str) -> tuple[str, str]:
    """同一タグ内の再実行で別ビルドを上書きしない添付ファイル名を返す。"""
    if not TAG_RE.match(tag):
        raise MappingArchiveError(f"タグ形式が不正です: {tag}")
    if not SHA256_RE.match(apk_sha256):
        raise MappingArchiveError("apkSha256 が 64 桁の小文字 hex ではありません")
    apk_id = apk_sha256[:ASSET_PREFIX_BYTES]
    return f"mapping-{tag}-{apk_id}.txt.gz", f"mapping-manifest-{tag}-{apk_id}.json"


def _validate_version_against_tag(tag: str, metadata: dict, expected_apk_name: str | None) -> tuple[str, int]:
    if metadata.get("applicationId") != PACKAGE or metadata.get("variantName") != "release":
        raise MappingArchiveError("output-metadata.json が配布対象の Release ではありません")
    elements = metadata.get("elements")
    if not isinstance(elements, list) or len(elements) != 1:
        raise MappingArchiveError("output-metadata.json の elements が単一ではありません")
    entry = elements[0]
    output_file = entry.get("outputFile")
    if expected_apk_name is not None and output_file != expected_apk_name:
        raise MappingArchiveError(f"outputFile ({output_file}) が期待値 ({expected_apk_name}) と一致しません")
    version_name, version_code = entry.get("versionName"), entry.get("versionCode")
    if not isinstance(version_name, str) or not version_name:
        raise MappingArchiveError("output-metadata.json に有効な versionName がありません")
    if not isinstance(version_code, int) or isinstance(version_code, bool) or version_code <= 0:
        raise MappingArchiveError("output-metadata.json に有効な versionCode がありません")
    if tag != f"v{version_name}":
        raise MappingArchiveError(f"タグ ({tag}) と APK の versionName ({version_name}) が一致しません")
    return version_name, version_code


def serialize_manifest(manifest: dict) -> bytes:
    """再実行時にバイト一致する決定的 JSON 表現へ変換する。"""
    return (json.dumps(manifest, ensure_ascii=False, indent=2, sort_keys=True) + "\n").encode("utf-8")


def validate_manifest_schema(manifest: dict) -> None:
    """mapping-manifest.json の必須項目と型・形式を検証する。"""
    if not isinstance(manifest, dict):
        raise MappingArchiveError("mapping-manifest.json がオブジェクトではありません")
    missing = [key for key in REQUIRED_MANIFEST_KEYS if key not in manifest]
    if missing:
        raise MappingArchiveError(f"mapping-manifest.json に必須項目がありません: {', '.join(missing)}")
    if manifest["schemaVersion"] != MANIFEST_SCHEMA_VERSION:
        raise MappingArchiveError(f"未対応の manifest schemaVersion です: {manifest['schemaVersion']}")
    if not isinstance(manifest["tag"], str) or not TAG_RE.match(manifest["tag"]):
        raise MappingArchiveError("manifest の tag が不正です")
    if not isinstance(manifest["commit"], str) or not COMMIT_RE.match(manifest["commit"]):
        raise MappingArchiveError("manifest の commit が 40 桁小文字 hex ではありません")
    if not isinstance(manifest["versionName"], str) or manifest["tag"] != f"v{manifest['versionName']}":
        raise MappingArchiveError("manifest の tag と versionName が一致しません")
    code = manifest["versionCode"]
    if not isinstance(code, int) or isinstance(code, bool) or code <= 0:
        raise MappingArchiveError("manifest の versionCode が正の整数ではありません")
    for sha_key in ("apkSha256", "mappingSha256", "mappingGzipSha256"):
        if not isinstance(manifest[sha_key], str) or not SHA256_RE.match(manifest[sha_key]):
            raise MappingArchiveError(f"manifest の {sha_key} が不正です")
    expected_gz, expected_mf = asset_filenames(manifest["tag"], manifest["apkSha256"])
    if manifest["mappingGzipFile"] != expected_gz or manifest["manifestFile"] != expected_mf:
        raise MappingArchiveError("manifest のファイル名規則が apkSha256 / tag と一致しません")
    if not isinstance(manifest["pgMapId"], str) or not manifest["pgMapId"]:
        raise MappingArchiveError("manifest の pgMapId が空です")
    if not isinstance(manifest["r8Version"], str) or not manifest["r8Version"]:
        raise MappingArchiveError("manifest の r8Version が空です")
    if manifest["isPrerelease"] is not is_prerelease_tag(manifest["tag"]):
        raise MappingArchiveError("manifest の isPrerelease が tag と一致しません")


def verify_archived_pair(
    gz_path: Path,
    manifest_path: Path,
    expected_apk_sha256: str | None = None,
    extract_to: Path | None = None,
) -> dict:
    """gzip 圧縮済み mapping と manifest の整合性を展開して検証する。"""
    try:
        manifest = json.loads(manifest_path.read_text(encoding="utf-8"))
    except (OSError, UnicodeDecodeError, json.JSONDecodeError) as exc:
        raise MappingArchiveError(f"manifest を読み込めません: {exc}") from exc
    validate_manifest_schema(manifest)
    if expected_apk_sha256 is not None and manifest["apkSha256"] != expected_apk_sha256:
        raise MappingArchiveError("manifest の apkSha256 が指定 APK と一致しません")
    gz_sha256, gz_bytes = sha256_file(gz_path)
    if gz_sha256 != manifest["mappingGzipSha256"] or gz_bytes != manifest["mappingGzipBytes"]:
        raise MappingArchiveError("mapping gzip の SHA-256 またはサイズが manifest と一致しません")
    temporary_path = None
    try:
        with gzip.open(gz_path, "rb") as gz:
            if extract_to is None:
                header, raw_sha256, raw_bytes = _stream_digest_and_header(gz)
            else:
                extract_to.parent.mkdir(parents=True, exist_ok=True)
                with tempfile.NamedTemporaryFile(
                    dir=extract_to.parent, prefix=f".{extract_to.name}.", suffix=".tmp", delete=False,
                ) as out_fh:
                    temporary_path = Path(out_fh.name)
                    header, raw_sha256, raw_bytes = _stream_digest_and_header(gz, out_fh)
        if raw_sha256 != manifest["mappingSha256"] or raw_bytes != manifest["mappingBytes"]:
            raise MappingArchiveError("展開後 mapping.txt の SHA-256 またはサイズが manifest と一致しません")
        if header["pg_map_id"] != manifest["pgMapId"]:
            raise MappingArchiveError("展開後 mapping.txt の pg_map_id が manifest と一致しません")
        if header["compiler_version"] != manifest["r8Version"]:
            raise MappingArchiveError("展開後 mapping.txt の r8Version が manifest と一致しません")
        if temporary_path is not None:
            os.replace(temporary_path, extract_to)
            temporary_path = None
    except (OSError, EOFError) as exc:
        raise MappingArchiveError(f"mapping gzip の展開・復元に失敗しました: {exc}") from exc
    finally:
        if temporary_path is not None:
            temporary_path.unlink(missing_ok=True)
    return manifest


def prepare_archive(
    tag: str,
    commit: str,
    apk_path: Path,
    mapping_path: Path,
    metadata_path: Path,
    output_dir: Path,
    expected_apk_name: str | None = "app-release.apk",
) -> tuple[Path, Path, dict]:
    """Release APK に対応する gzip 圧縮 mapping と manifest を生成・自己検証する。"""
    if not TAG_RE.match(tag):
        raise MappingArchiveError(f"タグ形式が不正です: {tag}")
    if not COMMIT_RE.match(commit):
        raise MappingArchiveError("commit は 40 桁の小文字 hex で指定してください")
    for path, label in ((apk_path, "APK"), (mapping_path, "mapping.txt"), (metadata_path, "output-metadata.json")):
        if not path.is_file():
            raise MappingArchiveError(f"{label} ファイルが見つかりません: {path}")
    try:
        metadata = json.loads(metadata_path.read_text(encoding="utf-8"))
    except (OSError, UnicodeDecodeError, json.JSONDecodeError) as exc:
        raise MappingArchiveError(f"output-metadata.json を読み込めません: {exc}") from exc
    version_name, version_code = _validate_version_against_tag(tag, metadata, expected_apk_name)
    apk_sha256, _ = sha256_file(apk_path)
    gz_name, manifest_name = asset_filenames(tag, apk_sha256)
    output_dir.mkdir(parents=True, exist_ok=True)
    gz_path, manifest_path = output_dir / gz_name, output_dir / manifest_name
    with mapping_path.open("rb") as src, gz_path.open("wb") as raw_out:
        with gzip.GzipFile(filename="mapping.txt", mode="wb", fileobj=raw_out, mtime=0) as gz:
            header, mapping_sha256, mapping_bytes = _stream_digest_and_header(src, gz)
    gz_sha256, gz_bytes = sha256_file(gz_path)
    manifest: dict = {
        "schemaVersion": MANIFEST_SCHEMA_VERSION,
        "tag": tag, "commit": commit,
        "versionName": version_name, "versionCode": version_code,
        "apkSha256": apk_sha256, "pgMapId": header["pg_map_id"],
        "mappingSha256": mapping_sha256, "r8Version": header["compiler_version"],
        "mappingGzipSha256": gz_sha256, "mappingGzipFile": gz_name, "manifestFile": manifest_name,
        "mappingBytes": mapping_bytes, "mappingGzipBytes": gz_bytes,
        "isPrerelease": is_prerelease_tag(tag),
    }
    if header.get("compiler"):
        manifest["mappingCompiler"] = header["compiler"]
    if header.get("pg_map_hash"):
        manifest["pgMapHash"] = header["pg_map_hash"]
    manifest_path.write_bytes(serialize_manifest(manifest))
    verify_archived_pair(gz_path, manifest_path, expected_apk_sha256=apk_sha256)
    return gz_path, manifest_path, manifest


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="R8 mapping.txt の圧縮・マニフェスト作成・照合")
    sub = parser.add_subparsers(dest="command", required=True)
    prep = sub.add_parser("prepare", help="mapping.txt を圧縮し manifest を生成する")
    prep.add_argument("--tag", required=True)
    prep.add_argument("--commit", required=True)
    prep.add_argument("--apk", required=True, type=Path)
    prep.add_argument("--mapping", required=True, type=Path)
    prep.add_argument("--metadata", required=True, type=Path)
    prep.add_argument("--output-dir", required=True, type=Path)
    prep.add_argument("--expected-apk-name", default="app-release.apk")
    ver = sub.add_parser("verify", help="圧縮済み mapping と manifest を展開・照合する")
    ver.add_argument("--mapping-gz", required=True, type=Path)
    ver.add_argument("--manifest", required=True, type=Path)
    ver.add_argument("--apk", type=Path)
    ver.add_argument("--extract-to", type=Path)
    args = parser.parse_args(argv)
    try:
        if args.command == "prepare":
            gz_path, manifest_path, manifest = prepare_archive(
                args.tag, args.commit, args.apk, args.mapping, args.metadata, args.output_dir,
                expected_apk_name=args.expected_apk_name or None,
            )
            print(f"Prepared {gz_path.name} ({manifest['mappingGzipBytes']} bytes) and {manifest_path.name}")
            print(f"tag={manifest['tag']} apkSha256={manifest['apkSha256']} pgMapId={manifest['pgMapId']}")
        else:
            expected_apk_sha = sha256_file(args.apk)[0] if args.apk is not None else None
            manifest = verify_archived_pair(args.mapping_gz, args.manifest, expected_apk_sha, args.extract_to)
            print(f"Verified tag={manifest['tag']} apkSha256={manifest['apkSha256']} pgMapId={manifest['pgMapId']}")
        return 0
    except MappingArchiveError as exc:
        print(f"ERROR: {exc}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    sys.exit(main())
