"""upload_r8_mapping.py の誤送信防止・非上書き再実行・事後照合テスト。"""

from __future__ import annotations

import contextlib
import io
import json
from pathlib import Path
import sys
import tempfile
import unittest
from urllib.error import HTTPError

SCRIPT_DIR = Path(__file__).resolve().parent
if str(SCRIPT_DIR) not in sys.path:
    sys.path.insert(0, str(SCRIPT_DIR))

import r8_mapping_archive as archive  # noqa: E402
import upload_r8_mapping as uploader  # noqa: E402

SOURCE_REPO = "stm7128/HycoHyco"
MAPPINGS_REPO = "stm7128/hycohyco-mappings"
FAKE_TOKEN = "github_pat_FAKE_SECRET_DO_NOT_LEAK_12345"
SAMPLE_COMMIT = "0123456789abcdef0123456789abcdef01234567"
SAMPLE_MAPPING = """# compiler: R8
# compiler_version: 9.5.29
# min_api: 26
# pg_map_id: deadbeefcafebabe0123456789abcdef0123456789abcdef0123456789abcdef
com.github.stm7128.hycohyco.SecretMarkerClass -> a.b.c:
    1:1:void secretMethod():10:10 -> d
"""


class FakeGitHubState:
    def __init__(self, repo_info: dict | None = None) -> None:
        self.repo_info = repo_info or {
            "full_name": MAPPINGS_REPO,
            "private": True,
            "visibility": "private",
            "archived": False,
            "permissions": {"push": True},
        }
        self.releases: dict[str, dict] = {}
        self.assets_data: dict[int, bytes] = {}
        self.next_asset_id = 1
        self.upload_calls: list[str] = []
        self.redirect_asset_download = False
        self.redirect_host = "objects.githubusercontent.com"
        self.last_redirect_auth: str | None = "NOT_CALLED"
        self.corrupt_next_download = False
        self.api_status_override: dict[str, int] = {}

    def create_opener(self):
        state = self

        class _Resp:
            def __init__(self, status: int, body: bytes) -> None:
                self.status = status
                self._body = body

            def read(self) -> bytes:
                return self._body

            def __enter__(self):
                return self

            def __exit__(self, *_):
                return False

        class _Opener:
            def open(self, req, timeout=60):  # noqa: ARG002
                url = req.full_url
                method = req.get_method()
                if url.startswith(f"https://{state.redirect_host}/"):
                    state.last_redirect_auth = req.headers.get("Authorization")
                    asset_id = int(url.rsplit("/", 1)[1])
                    body = state.assets_data[asset_id]
                    if state.corrupt_next_download:
                        state.corrupt_next_download = False
                        body = body + b"corrupt"
                    return _Resp(200, body)
                for suffix, status in state.api_status_override.items():
                    if url.endswith(suffix):
                        raise HTTPError(url, status, "override", hdrs={}, fp=io.BytesIO(b"secret body"))
                if method == "GET" and url == f"https://api.github.com/repos/{MAPPINGS_REPO}":
                    return _Resp(200, json.dumps(state.repo_info).encode("utf-8"))
                prefix = f"https://api.github.com/repos/{MAPPINGS_REPO}/releases/tags/"
                if method == "GET" and url.startswith(prefix):
                    tag = url[len(prefix):]
                    if tag not in state.releases:
                        raise HTTPError(url, 404, "Not Found", hdrs={}, fp=io.BytesIO(b"{}"))
                    return _Resp(200, json.dumps(state.releases[tag]).encode("utf-8"))
                if method == "POST" and url == f"https://api.github.com/repos/{MAPPINGS_REPO}/releases":
                    payload = json.loads(req.data.decode("utf-8"))
                    tag = payload["tag_name"]
                    rel = {
                        "tag_name": tag,
                        "prerelease": payload["prerelease"],
                        "upload_url": f"https://uploads.github.com/repos/{MAPPINGS_REPO}/releases/1/assets{{?name,label}}",
                        "assets": [],
                    }
                    state.releases[tag] = rel
                    return _Resp(201, json.dumps(rel).encode("utf-8"))
                if method == "POST" and url.startswith(f"https://uploads.github.com/repos/{MAPPINGS_REPO}/releases/1/assets?name="):
                    name = url.split("?name=", 1)[1]
                    state.upload_calls.append(name)
                    aid = state.next_asset_id
                    state.next_asset_id += 1
                    state.assets_data[aid] = req.data
                    asset = {
                        "id": aid,
                        "name": name,
                        "state": "uploaded",
                        "size": len(req.data),
                        "url": f"https://api.github.com/repos/{MAPPINGS_REPO}/releases/assets/{aid}",
                    }
                    state.releases[next(iter(state.releases))]["assets"].append(asset)
                    return _Resp(201, json.dumps(asset).encode("utf-8"))
                asset_prefix = f"https://api.github.com/repos/{MAPPINGS_REPO}/releases/assets/"
                if method == "GET" and url.startswith(asset_prefix):
                    aid = int(url[len(asset_prefix):])
                    if state.redirect_asset_download:
                        raise HTTPError(
                            url, 302, "Found",
                            hdrs={"Location": f"https://{state.redirect_host}/asset/{aid}"},
                            fp=io.BytesIO(b""),
                        )
                    body = state.assets_data[aid]
                    if state.corrupt_next_download:
                        state.corrupt_next_download = False
                        body = body + b"corrupt"
                    return _Resp(200, body)
                raise AssertionError(f"Unexpected request: {method} {url}")

        return _Opener()


def _prepare(root: Path, tag: str = "v1.12.0", apk_bytes: bytes = b"apk-v1") -> tuple[Path, Path, dict]:
    apk = root / "app-release.apk"
    apk.write_bytes(apk_bytes)
    mapping = root / "mapping.txt"
    mapping.write_text(SAMPLE_MAPPING, encoding="utf-8")
    meta = root / "output-metadata.json"
    meta.write_text(
        json.dumps(
            {
                "applicationId": archive.PACKAGE,
                "variantName": "release",
                "elements": [{"outputFile": "app-release.apk", "versionCode": 24, "versionName": tag[1:]}],
            }
        ),
        encoding="utf-8",
    )
    return archive.prepare_archive(tag, SAMPLE_COMMIT, apk, mapping, meta, root / f"out-{len(apk_bytes)}")


class UploadR8MappingTest(unittest.TestCase):
    def test_starter_asset_requires_manual_recovery(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            gz, mf, _ = _prepare(root)
            state = FakeGitHubState()
            client = uploader.GitHubApiClient(FAKE_TOKEN, opener=state.create_opener())
            uploader.upload_and_verify(client, MAPPINGS_REPO, gz, mf)
            asset = next(a for a in state.releases["v1.12.0"]["assets"] if a["name"] == gz.name)
            asset.update(state="starter", size=0)
            with self.assertRaisesRegex(uploader.MappingUploadError, "starter.*手動削除") as error:
                uploader.upload_and_verify(client, MAPPINGS_REPO, gz, mf)
            self.assertIn(gz.name, str(error.exception))
            asset["size"] = 1
            with self.assertRaises(uploader.MappingUploadError) as error:
                uploader.upload_and_verify(client, MAPPINGS_REPO, gz, mf)
            self.assertNotIn("手動削除", str(error.exception))
            self.assertEqual(2, len(state.upload_calls))

    def test_validate_destination_config_rejects_unsafe_values(self) -> None:
        self.assertEqual(MAPPINGS_REPO, uploader.validate_destination_config(MAPPINGS_REPO, SOURCE_REPO, FAKE_TOKEN, "stm7128"))
        for mappings, source, token, owner in (
            (MAPPINGS_REPO, SOURCE_REPO, "", "stm7128"),
            ("", SOURCE_REPO, FAKE_TOKEN, "stm7128"),
            (MAPPINGS_REPO, "", FAKE_TOKEN, "stm7128"),
            (SOURCE_REPO, SOURCE_REPO, FAKE_TOKEN, "stm7128"),
            ("stm7128/other-repo", SOURCE_REPO, FAKE_TOKEN, "stm7128"),
            ("other/hycohyco-mappings", SOURCE_REPO, FAKE_TOKEN, "stm7128"),
        ):
            with self.subTest(mappings=mappings, source=source, token=bool(token), owner=owner):
                with self.assertRaises(uploader.MappingUploadError):
                    uploader.validate_destination_config(mappings, source, token, owner)

    def test_normal_upload_rerun_partial_recovery_and_coexistence(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            gz1, mf1, _ = _prepare(root, "v1.12.0-rc.1", b"apk-build-1")
            state = FakeGitHubState()
            state.redirect_asset_download = True
            client = uploader.GitHubApiClient(FAKE_TOKEN, opener=state.create_opener())

            res1 = uploader.upload_and_verify(client, MAPPINGS_REPO, gz1, mf1)
            self.assertEqual(("uploaded", "uploaded"), (res1["gz"], res1["manifest"]))
            self.assertIsNone(state.last_redirect_auth)
            self.assertTrue(state.releases["v1.12.0-rc.1"]["prerelease"])
            self.assertEqual(2, len(state.upload_calls))

            # 同一組の再実行は上書きせず再利用する
            res2 = uploader.upload_and_verify(client, MAPPINGS_REPO, gz1, mf1)
            self.assertEqual(("reused", "reused"), (res2["gz"], res2["manifest"]))
            self.assertEqual(2, len(state.upload_calls))

            # 片方（manifest）欠落時の再試行は既存 gz を上書きせず manifest だけ補完する
            rel = state.releases["v1.12.0-rc.1"]
            rel["assets"] = [a for a in rel["assets"] if a["name"] == gz1.name]
            res3 = uploader.upload_and_verify(client, MAPPINGS_REPO, gz1, mf1)
            self.assertEqual(("reused", "uploaded"), (res3["gz"], res3["manifest"]))
            self.assertEqual(3, len(state.upload_calls))

            # 同タグで別 APK SHA-256 のビルドは既存の組を上書きせず共存保存する
            gz2, mf2, _ = _prepare(root, "v1.12.0-rc.1", b"apk-build-2-different")
            res4 = uploader.upload_and_verify(client, MAPPINGS_REPO, gz2, mf2)
            self.assertEqual(("uploaded", "uploaded"), (res4["gz"], res4["manifest"]))
            self.assertEqual(4, len(rel["assets"]))

    def test_refuses_overwrite_on_conflicting_asset_and_post_verify_mismatch(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            gz, mf, _ = _prepare(root)
            state = FakeGitHubState()
            client = uploader.GitHubApiClient(FAKE_TOKEN, opener=state.create_opener())
            uploader.upload_and_verify(client, MAPPINGS_REPO, gz, mf)

            # 同名既存アセットの内容改ざん時は上書き拒否
            gz_asset_id = state.releases["v1.12.0"]["assets"][0]["id"]
            state.assets_data[gz_asset_id] = b"different-content"
            with self.assertRaises(uploader.MappingUploadError):
                uploader.upload_and_verify(client, MAPPINGS_REPO, gz, mf)
            self.assertEqual(2, len(state.upload_calls))

            # アップロード後の検証ダウンロード破損でも失敗（publish 停止）
            state2 = FakeGitHubState()
            state2.corrupt_next_download = True
            client2 = uploader.GitHubApiClient(FAKE_TOKEN, opener=state2.create_opener())
            with self.assertRaises(uploader.MappingUploadError):
                uploader.upload_and_verify(client2, MAPPINGS_REPO, gz, mf)

    def test_rejects_public_internal_archived_auth_error_redirect_and_no_secret_leak(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            gz, mf, _ = _prepare(root)
            bad_repos = [
                {"full_name": MAPPINGS_REPO, "private": False, "visibility": "public"},
                {"full_name": MAPPINGS_REPO, "private": True, "visibility": "internal"},
                {"full_name": MAPPINGS_REPO, "private": True, "visibility": "private", "archived": True},
                {"full_name": "other/renamed", "private": True, "visibility": "private"},
                {"full_name": MAPPINGS_REPO, "private": True, "visibility": "private", "permissions": {"push": False}},
            ]
            for info in bad_repos:
                state = FakeGitHubState(repo_info=info)
                client = uploader.GitHubApiClient(FAKE_TOKEN, opener=state.create_opener())
                with self.subTest(info=info), self.assertRaises(uploader.MappingUploadError):
                    uploader.upload_and_verify(client, MAPPINGS_REPO, gz, mf)
                self.assertEqual([], state.upload_calls)

            for status in (301, 401, 403, 404):
                state = FakeGitHubState()
                state.api_status_override[f"/repos/{MAPPINGS_REPO}"] = status
                client = uploader.GitHubApiClient(FAKE_TOKEN, opener=state.create_opener())
                with self.subTest(status=status), self.assertRaises(uploader.MappingUploadError) as ctx:
                    uploader.upload_and_verify(client, MAPPINGS_REPO, gz, mf)
                self.assertNotIn(FAKE_TOKEN, str(ctx.exception))
                self.assertNotIn("SecretMarkerClass", str(ctx.exception))

            # 非許可ホストへの 302 リダイレクト拒否
            state_redir = FakeGitHubState()
            uploader.upload_and_verify(uploader.GitHubApiClient(FAKE_TOKEN, opener=state_redir.create_opener()), MAPPINGS_REPO, gz, mf)
            state_redir.redirect_asset_download = True
            state_redir.redirect_host = "evil.example.com"
            with self.assertRaises(uploader.MappingUploadError):
                uploader.upload_and_verify(uploader.GitHubApiClient(FAKE_TOKEN, opener=state_redir.create_opener()), MAPPINGS_REPO, gz, mf)

            # CLI 失敗時の標準エラー出力に秘密情報が混ざらない
            buf = io.StringIO()
            with contextlib.redirect_stderr(buf):
                rc = uploader.main(["--mapping-gz", str(gz), "--manifest", str(mf), "--mappings-repo", SOURCE_REPO, "--source-repo", SOURCE_REPO])
            self.assertEqual(1, rc)
            self.assertNotIn(FAKE_TOKEN, buf.getvalue())
            self.assertNotIn("SecretMarkerClass", buf.getvalue())


if __name__ == "__main__":
    unittest.main()
