"""r8_mapping_archive.py の単体テストと合成スタックトレース retrace 検証。"""

from __future__ import annotations

import gzip
import json
import os
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
import unittest

SCRIPT_DIR = Path(__file__).resolve().parent
if str(SCRIPT_DIR) not in sys.path:
    sys.path.insert(0, str(SCRIPT_DIR))

import r8_mapping_archive as archive  # noqa: E402

SAMPLE_COMMIT = "0123456789abcdef0123456789abcdef01234567"
SAMPLE_MAPPING = """# compiler: R8
# compiler_version: 9.5.29
# min_api: 26
# common_typos_disable
# {"id":"com.android.tools.r8.mapping","version":"2.2"}
# pg_map_id: deadbeefcafebabe0123456789abcdef0123456789abcdef0123456789abcdef
# pg_map_hash: SHA-256 1111111111111111111111111111111111111111111111111111111111111111
com.github.stm7128.hycohyco.player.SyntheticSample -> a.b.c:
# {"id":"sourceFile","fileName":"SyntheticSample.kt"}
    1:1:void verifyPreview():12:12 -> d
"""


def _write_inputs(
    root: Path,
    version_name: str = "1.12.0",
    version_code: int = 24,
    apk_bytes: bytes = b"fake-signed-apk-v1",
    mapping_text: str = SAMPLE_MAPPING,
    output_file: str = "app-release.apk",
) -> tuple[Path, Path, Path]:
    apk = root / output_file
    apk.write_bytes(apk_bytes)
    mapping = root / "mapping.txt"
    mapping.write_text(mapping_text, encoding="utf-8")
    metadata = root / "output-metadata.json"
    metadata.write_text(
        json.dumps(
            {
                "applicationId": archive.PACKAGE,
                "variantName": "release",
                "elements": [
                    {
                        "outputFile": output_file,
                        "versionCode": version_code,
                        "versionName": version_name,
                    }
                ],
            }
        ),
        encoding="utf-8",
    )
    return apk, mapping, metadata


def _find_d8_jar() -> Path | None:
    sdk_roots = []
    for env_name in ("ANDROID_HOME", "ANDROID_SDK_ROOT"):
        if os.environ.get(env_name):
            sdk_roots.append(Path(os.environ[env_name]))
    local_props = Path(__file__).resolve().parents[2] / "local.properties"
    if local_props.is_file():
        for line in local_props.read_text(encoding="utf-8").splitlines():
            if line.startswith("sdk.dir="):
                raw = line.split("=", 1)[1].replace("\\\\", "\\").replace("\\:", ":")
                sdk_roots.append(Path(raw))
    for sdk in sdk_roots:
        bt = sdk / "build-tools"
        if bt.is_dir():
            jars = sorted(bt.glob("*/lib/d8.jar"))
            if jars:
                return jars[-1]
    return None


class R8MappingArchiveTest(unittest.TestCase):
    def test_prepare_and_verify_release_and_prerelease(self) -> None:
        for tag, version, prerelease in (("v1.12.0", "1.12.0", False), ("v1.12.0-rc.1", "1.12.0-rc.1", True)):
            with self.subTest(tag=tag), tempfile.TemporaryDirectory() as tmp:
                root = Path(tmp)
                apk, mapping, metadata = _write_inputs(root, version_name=version)
                out_dir = root / "out"
                gz_path, mf_path, manifest = archive.prepare_archive(tag, SAMPLE_COMMIT, apk, mapping, metadata, out_dir)
                self.assertTrue(gz_path.is_file())
                self.assertTrue(mf_path.is_file())
                self.assertEqual(tag, manifest["tag"])
                self.assertEqual(SAMPLE_COMMIT, manifest["commit"])
                self.assertEqual(version, manifest["versionName"])
                self.assertEqual(24, manifest["versionCode"])
                self.assertEqual("9.5.29", manifest["r8Version"])
                self.assertIs(prerelease, manifest["isPrerelease"])
                for key in ("apkSha256", "pgMapId", "mappingSha256", "mappingGzipSha256"):
                    self.assertTrue(manifest[key])
                expected_apk_sha, _ = archive.sha256_file(apk)
                self.assertIn(expected_apk_sha[:12], gz_path.name)
                self.assertIn(expected_apk_sha[:12], mf_path.name)

                # 再実行しても同一バイト列になる（時刻非依存・決定的 gzip）
                out_dir2 = root / "out2"
                gz2, mf2, _ = archive.prepare_archive(tag, SAMPLE_COMMIT, apk, mapping, metadata, out_dir2)
                self.assertEqual(gz_path.read_bytes(), gz2.read_bytes())
                self.assertEqual(mf_path.read_bytes(), mf2.read_bytes())

                restored = root / "restored-mapping.txt"
                verified = archive.verify_archived_pair(gz_path, mf_path, expected_apk_sha, restored)
                self.assertEqual(manifest, verified)
                self.assertEqual(mapping.read_bytes(), restored.read_bytes())

    def test_rejects_mismatched_metadata_missing_header_and_corruption(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            apk, mapping, metadata = _write_inputs(root)
            with self.assertRaises(archive.MappingArchiveError):
                archive.prepare_archive("v2.0.0", SAMPLE_COMMIT, apk, mapping, metadata, root / "o1")
            with self.assertRaises(archive.MappingArchiveError):
                archive.prepare_archive("v1.12.0", "badsha", apk, mapping, metadata, root / "o2")

            bad_map = root / "bad-mapping.txt"
            bad_map.write_text("# compiler: R8\na.b -> c:\n", encoding="utf-8")
            with self.assertRaises(archive.MappingArchiveError):
                archive.prepare_archive("v1.12.0", SAMPLE_COMMIT, apk, bad_map, metadata, root / "o3")

            gz_path, mf_path, _ = archive.prepare_archive("v1.12.0", SAMPLE_COMMIT, apk, mapping, metadata, root / "ok")
            with self.assertRaises(archive.MappingArchiveError):
                archive.verify_archived_pair(gz_path, mf_path, expected_apk_sha256="f" * 64)

            corrupted_gz = root / "corrupted.txt.gz"
            corrupted_gz.write_bytes(gzip.compress(SAMPLE_MAPPING.encode("utf-8") + b"\n"))
            with self.assertRaises(archive.MappingArchiveError):
                archive.verify_archived_pair(corrupted_gz, mf_path)

    def test_retrace_synthetic_stacktrace_after_extract_and_verify(self) -> None:
        d8_jar = _find_d8_jar()
        java_bin = shutil.which("java")
        if d8_jar is None or java_bin is None:
            self.skipTest("ローカルに java または build-tools d8.jar がありません")
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            apk, mapping, metadata = _write_inputs(root)
            gz_path, mf_path, _ = archive.prepare_archive("v1.12.0", SAMPLE_COMMIT, apk, mapping, metadata, root / "out")
            apk_sha, _ = archive.sha256_file(apk)
            restored = root / "mapping-restored.txt"
            archive.verify_archived_pair(gz_path, mf_path, apk_sha, restored)
            trace = root / "trace.txt"
            trace.write_text(
                "\n".join(
                    [
                        "Exception in thread \"main\" java.lang.IllegalStateException",
                        "\tat a.b.c.d(Unknown Source:1)",
                    ]
                )
                + "\n",
                encoding="utf-8",
            )
            proc = subprocess.run(
                [java_bin, "-cp", str(d8_jar), "com.android.tools.r8.retrace.Retrace", str(restored), str(trace)],
                capture_output=True,
                text=True,
                timeout=30,
                check=False,
            )
            self.assertEqual(0, proc.returncode, proc.stderr)
            self.assertIn("com.github.stm7128.hycohyco.player.SyntheticSample.verifyPreview", proc.stdout)
            self.assertIn("SyntheticSample.kt:12", proc.stdout)

    def test_failed_verification_preserves_existing_extract_and_cleans_temporary_file(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            apk, mapping, metadata = _write_inputs(root)
            gz, mf, _ = archive.prepare_archive("v1.12.0", SAMPLE_COMMIT, apk, mapping, metadata, root / "out")
            target = root / "restored.txt"
            target.write_bytes(b"preserve me")
            bad_manifest = root / "bad.json"
            payload = json.loads(mf.read_text(encoding="utf-8"))
            payload["mappingSha256"] = "f" * 64
            bad_manifest.write_text(json.dumps(payload), encoding="utf-8")
            with self.assertRaises(archive.MappingArchiveError):
                archive.verify_archived_pair(gz, bad_manifest, extract_to=target)
            self.assertEqual(b"preserve me", target.read_bytes())
            self.assertEqual([], list(root.glob(".restored.txt.*.tmp")))
            archive.verify_archived_pair(gz, mf, extract_to=target)
            self.assertEqual(mapping.read_bytes(), target.read_bytes())


if __name__ == "__main__":
    unittest.main()
