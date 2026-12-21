"""R8 mapping.txt.gz と manifest を専用 Private リポジトリの Release へ非上書き保管する。"""

from __future__ import annotations

import argparse
import json
import os
from pathlib import Path
import re
import sys
import tempfile
from urllib.error import HTTPError, URLError
from urllib.parse import quote, urlparse
from urllib.request import HTTPRedirectHandler, Request, build_opener

SCRIPT_DIR = Path(__file__).resolve().parent
if str(SCRIPT_DIR) not in sys.path:
    sys.path.insert(0, str(SCRIPT_DIR))

from r8_mapping_archive import (  # noqa: E402
    MappingArchiveError, serialize_manifest, sha256_file,
    validate_manifest_schema, verify_archived_pair,
)

REQUIRED_REPO_NAME = "hycohyco-mappings"
REPO_FULL_NAME_RE = re.compile(r"^[A-Za-z0-9_.-]+/hycohyco-mappings$")
API_VERSION = "2022-11-28"
DEFAULT_API_BASE = "https://api.github.com"
ALLOWED_UPLOAD_HOST = "uploads.github.com"
ALLOWED_DOWNLOAD_HOSTS = frozenset({"objects.githubusercontent.com", "release-assets.githubusercontent.com"})
REQUEST_TIMEOUT_SEC = 60


class MappingUploadError(RuntimeError):
    """非公開保管の事前検証・送信・事後照合で発生した安全なエラー。"""


class _NoRedirectHandler(HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None


def _require_https_host(url: str, allowed_hosts: set[str] | frozenset[str], message: str) -> None:
    parsed = urlparse(url)
    if parsed.scheme != "https" or parsed.hostname not in allowed_hosts or parsed.username or parsed.password:
        raise MappingUploadError(message)


class GitHubApiClient:
    """GitHub REST API の最小ラッパー（標準ライブラリのみ・リダイレクト制御）。"""

    def __init__(self, token: str, api_base: str = DEFAULT_API_BASE, opener=None) -> None:
        self._token = token
        self._api_base = api_base.rstrip("/")
        self._opener = opener if opener is not None else build_opener(_NoRedirectHandler())

    def _headers(self, accept: str = "application/vnd.github+json", content_type: str | None = None) -> dict[str, str]:
        headers = {
            "Authorization": f"Bearer {self._token}", "Accept": accept,
            "X-GitHub-Api-Version": API_VERSION, "User-Agent": "hycohyco-r8-mapping-archive",
        }
        if content_type is not None:
            headers["Content-Type"] = content_type
        return headers

    def _send(self, url: str, method: str, headers: dict[str, str], data: bytes | None = None, allow_redirect: bool = False) -> tuple[int, bytes, str]:
        req = Request(url, data=data, headers=headers, method=method)
        try:
            with self._opener.open(req, timeout=REQUEST_TIMEOUT_SEC) as resp:
                return int(resp.status), resp.read(), ""
        except HTTPError as exc:
            status = int(exc.code)
            location = exc.headers.get("Location", "") if exc.headers is not None else ""
            try:
                exc.read()
            except OSError:
                pass
            finally:
                exc.close()
            if status in (301, 302, 303, 307, 308):
                if allow_redirect and location:
                    return status, b"", location
                raise MappingUploadError(f"予期しないリダイレクトを拒否しました (HTTP {status})") from None
            if status == 401:
                raise MappingUploadError("GitHub 認証に失敗しました (HTTP 401)。PAT を確認してください") from None
            if status == 403:
                raise MappingUploadError("GitHub 権限が不足しています (HTTP 403)。PAT の対象と Contents 権限を確認してください") from None
            return status, b"", ""
        except (URLError, TimeoutError, OSError):
            raise MappingUploadError(f"GitHub API 通信に失敗しました ({method})") from None

    def request_json(self, method: str, path: str, payload: dict | None = None, allow_statuses: tuple[int, ...] = ()) -> tuple[int, dict | None]:
        data = json.dumps(payload).encode("utf-8") if payload is not None else None
        content_type = "application/json" if payload is not None else None
        status, body, _ = self._send(f"{self._api_base}{path}", method, self._headers(content_type=content_type), data)
        if status in allow_statuses:
            return status, None
        if not 200 <= status < 300:
            raise MappingUploadError(f"GitHub API 応答エラー ({method} HTTP {status})")
        try:
            return status, json.loads(body.decode("utf-8")) if body else {}
        except (UnicodeDecodeError, json.JSONDecodeError) as exc:
            raise MappingUploadError("GitHub API の JSON 応答を解析できません") from exc

    def upload_asset(self, upload_url_template: str, asset_name: str, file_path: Path, content_type: str) -> dict:
        base_url = upload_url_template.split("{", 1)[0]
        _require_https_host(base_url, {ALLOWED_UPLOAD_HOST}, "許可されていないアップロード先ホストです")
        payload = file_path.read_bytes()
        headers = self._headers(content_type=content_type)
        headers["Content-Length"] = str(len(payload))
        status, body, _ = self._send(f"{base_url}?name={quote(asset_name, safe='')}", "POST", headers, payload)
        if status == 422:
            raise MappingUploadError(f"既存アセットとの衝突または検証エラーにより送信を中止しました ({asset_name})")
        if not 200 <= status < 300:
            raise MappingUploadError(f"アセット送信に失敗しました ({asset_name}, HTTP {status})")
        try:
            return json.loads(body.decode("utf-8"))
        except (UnicodeDecodeError, json.JSONDecodeError) as exc:
            raise MappingUploadError("アップロード応答の JSON を解析できません") from exc

    def download_asset(self, asset_api_url: str, dest_path: Path) -> None:
        api_host = urlparse(self._api_base).hostname or ""
        _require_https_host(asset_api_url, {api_host}, "許可されていないダウンロード元ホストです")
        status, body, location = self._send(
            asset_api_url, "GET", self._headers(accept="application/octet-stream"), allow_redirect=True,
        )
        if status in (302, 303, 307):
            _require_https_host(location, ALLOWED_DOWNLOAD_HOSTS, "許可されていないアセット転送先ホストを拒否しました")
            # 署名付き URL へは Authorization ヘッダーを送らない。
            status, body, _ = self._send(location, "GET", {"User-Agent": "hycohyco-r8-mapping-archive"})
        elif status in (301, 308):
            raise MappingUploadError(f"予期しないリダイレクトを拒否しました (HTTP {status})")
        if not 200 <= status < 300:
            raise MappingUploadError(f"保管済みアセットの検証用取得に失敗しました (HTTP {status})")
        dest_path.write_bytes(body)


def validate_destination_config(mappings_repo: str, source_repo: str, token: str, expected_owner: str | None = None) -> str:
    """送信前に設定不足・宛先形式・公開先誤指定を厳格に拒否する。"""
    repo, src = mappings_repo.strip(), source_repo.strip()
    if not token or not token.strip():
        raise MappingUploadError("MAPPINGS_GITHUB_TOKEN が設定されていません")
    if not repo:
        raise MappingUploadError("MAPPINGS_REPOSITORY が設定されていません")
    if not src:
        raise MappingUploadError("GITHUB_REPOSITORY が設定されていません")
    if not REPO_FULL_NAME_RE.match(repo):
        raise MappingUploadError(f"宛先リポジトリは <owner>/{REQUIRED_REPO_NAME} 形式で指定してください")
    if repo.lower() == src.lower():
        raise MappingUploadError("ソース/公開リポジトリと同じ宛先には送信できません")
    if expected_owner and expected_owner.strip() and repo.split("/", 1)[0].lower() != expected_owner.strip().lower():
        raise MappingUploadError("宛先リポジトリのオーナーが許可されたオーナーと一致しません")
    return repo


def verify_private_repository(client: GitHubApiClient, mappings_repo: str) -> dict:
    """宛先リポジトリが存在し、厳密に Private かつ送信可能であることを確認する。"""
    status, info = client.request_json("GET", f"/repos/{mappings_repo}", allow_statuses=(404,))
    if status == 404 or info is None:
        raise MappingUploadError(f"宛先リポジトリが見つからないかアクセスできません: {mappings_repo}")
    full_name = info.get("full_name", "")
    if not isinstance(full_name, str) or full_name.lower() != mappings_repo.lower():
        raise MappingUploadError("宛先リポジトリの full_name が設定値と一致しません")
    if info.get("private") is not True or info.get("visibility") != "private":
        raise MappingUploadError("宛先リポジトリが非公開 (private) ではないため送信を中止しました")
    if info.get("archived") is True:
        raise MappingUploadError("宛先リポジトリがアーカイブ済みのため送信できません")
    permissions = info.get("permissions")
    if isinstance(permissions, dict) and permissions.get("push") is False:
        raise MappingUploadError("宛先リポジトリへの書き込み権限がありません")
    return info


def _get_or_create_release(client: GitHubApiClient, mappings_repo: str, manifest: dict) -> dict:
    tag = manifest["tag"]
    encoded_tag = quote(tag, safe="")
    status, release = client.request_json("GET", f"/repos/{mappings_repo}/releases/tags/{encoded_tag}", allow_statuses=(404,))
    if status != 404 and release is not None:
        return release
    payload = {
        "tag_name": tag, "name": f"HycoHyco {tag} R8 mapping",
        "body": f"R8 mapping archive for HycoHyco {tag}.\nAssets are keyed by tag and APK SHA-256 prefix and must not be overwritten.",
        "draft": False, "prerelease": bool(manifest["isPrerelease"]), "generate_release_notes": False,
    }
    status, created = client.request_json("POST", f"/repos/{mappings_repo}/releases", payload=payload, allow_statuses=(422,))
    if status == 422:
        _, existing = client.request_json("GET", f"/repos/{mappings_repo}/releases/tags/{encoded_tag}")
        if existing is None:
            raise MappingUploadError(f"Release {tag} の取得・作成に失敗しました")
        return existing
    if created is None:
        raise MappingUploadError(f"Release {tag} の作成応答が空です")
    return created


def _index_assets(release: dict) -> dict[str, dict]:
    assets = release.get("assets")
    if not isinstance(assets, list):
        return {}
    return {a["name"]: a for a in assets if isinstance(a, dict) and isinstance(a.get("name"), str)}


def _ensure_asset_non_overwriting(client: GitHubApiClient, release: dict, asset_name: str, local_path: Path, content_type: str, tmp_dir: Path) -> str:
    existing = _index_assets(release).get(asset_name)
    local_sha, local_size = sha256_file(local_path)
    if existing is not None:
        if existing.get("state") == "starter" and existing.get("size") == 0:
            raise MappingUploadError(
                f"未完了アセット {asset_name}（starter、0 バイト）。他の送信が終了したことを確認し、"
                "対象の Private Release からこの空アセットのみ手動削除して再実行してください"
            )
        if existing.get("state") != "uploaded":
            raise MappingUploadError(f"既存アセットが未完了状態のため上書きせず中止しました: {asset_name}")
        dl_path = tmp_dir / f"existing-{asset_name}"
        client.download_asset(existing.get("url", ""), dl_path)
        remote_sha, remote_size = sha256_file(dl_path)
        if remote_sha != local_sha or remote_size != local_size:
            raise MappingUploadError(f"同名の別内容アセットが既に存在するため上書きを拒否しました: {asset_name}")
        return "reused"
    client.upload_asset(release["upload_url"], asset_name, local_path, content_type)
    return "uploaded"


def upload_and_verify(client: GitHubApiClient, mappings_repo: str, gz_path: Path, manifest_path: Path) -> dict:
    """Private リポジトリの同一タグ Release へ非上書き保存し、再取得で整合性を確認する。"""
    if not gz_path.is_file() or not manifest_path.is_file():
        raise MappingUploadError("アップロード対象の mapping.txt.gz または manifest が見つかりません")
    try:
        manifest = json.loads(manifest_path.read_text(encoding="utf-8"))
        validate_manifest_schema(manifest)
        verify_archived_pair(gz_path, manifest_path)
    except (OSError, UnicodeDecodeError, json.JSONDecodeError, MappingArchiveError) as exc:
        raise MappingUploadError(f"送信前のローカル整合性検証に失敗しました: {exc}") from exc
    if gz_path.name != manifest["mappingGzipFile"] or manifest_path.name != manifest["manifestFile"]:
        raise MappingUploadError("アップロードファイル名が manifest 定義と一致しません")
    verify_private_repository(client, mappings_repo)
    release = _get_or_create_release(client, mappings_repo, manifest)
    expected_mf_bytes = serialize_manifest(manifest)
    with tempfile.TemporaryDirectory() as tmp:
        tmp_dir = Path(tmp)
        gz_action = _ensure_asset_non_overwriting(client, release, gz_path.name, gz_path, "application/gzip", tmp_dir)
        mf_action = _ensure_asset_non_overwriting(client, release, manifest_path.name, manifest_path, "application/json", tmp_dir)
        _, refreshed = client.request_json("GET", f"/repos/{mappings_repo}/releases/tags/{quote(manifest['tag'], safe='')}")
        if refreshed is None:
            raise MappingUploadError("送信後の Release 再取得に失敗しました")
        assets = _index_assets(refreshed)
        for name, expected_size in ((gz_path.name, manifest["mappingGzipBytes"]), (manifest_path.name, len(expected_mf_bytes))):
            asset = assets.get(name)
            if asset is None or asset.get("state") != "uploaded" or asset.get("size") != expected_size:
                raise MappingUploadError(f"送信後のアセット確認に失敗しました: {name}")
        verify_gz, verify_mf = tmp_dir / f"verify-{gz_path.name}", tmp_dir / f"verify-{manifest_path.name}"
        client.download_asset(assets[gz_path.name]["url"], verify_gz)
        client.download_asset(assets[manifest_path.name]["url"], verify_mf)
        try:
            verify_archived_pair(verify_gz, verify_mf, expected_apk_sha256=manifest["apkSha256"])
        except MappingArchiveError as exc:
            raise MappingUploadError(f"送信後の展開・整合性検証に失敗しました: {exc}") from exc
        if verify_mf.read_bytes() != expected_mf_bytes:
            raise MappingUploadError("送信後の manifest 内容がローカル生成値と一致しません")
    return {"repo": mappings_repo, "tag": manifest["tag"], "gz": gz_action, "manifest": mf_action, "pgMapId": manifest["pgMapId"]}


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="R8 mapping アーカイブを専用 Private リポジトリへ保管する")
    parser.add_argument("--mapping-gz", required=True, type=Path)
    parser.add_argument("--manifest", required=True, type=Path)
    parser.add_argument("--mappings-repo", default=os.environ.get("MAPPINGS_REPOSITORY", ""))
    parser.add_argument("--source-repo", default=os.environ.get("GITHUB_REPOSITORY", ""))
    parser.add_argument("--expected-owner", default=os.environ.get("MAPPINGS_EXPECTED_OWNER", ""))
    args = parser.parse_args(argv)
    token = os.environ.get("MAPPINGS_GITHUB_TOKEN", "")
    try:
        repo = validate_destination_config(args.mappings_repo, args.source_repo, token, args.expected_owner or None)
        result = upload_and_verify(GitHubApiClient(token), repo, args.mapping_gz, args.manifest)
        print(f"Archived R8 mapping to {result['repo']} tag={result['tag']} gz={result['gz']} manifest={result['manifest']} pgMapId={result['pgMapId']}")
        return 0
    except MappingUploadError as exc:
        print(f"ERROR: {exc}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    sys.exit(main())
