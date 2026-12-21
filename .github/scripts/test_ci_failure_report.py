"""CI 失敗要約レポートの日本語テスト名識別・安全性・分割互換テスト（R03・Y01）。"""

from __future__ import annotations

import json
from pathlib import Path
import re
import sys
import tempfile
import unittest

SCRIPT_DIR = Path(__file__).resolve().parent
if str(SCRIPT_DIR) not in sys.path:
    sys.path.insert(0, str(SCRIPT_DIR))

import ci_report_sanitizer as sanitizer  # noqa: E402
import generate_ci_failure_report as reporter  # noqa: E402

REDACTED_TEST_RE = re.compile(r"^redacted-test-[0-9a-f]{12}$")


class CiFailureReportTest(unittest.TestCase):
    def test_preserves_english_and_japanese_test_names_and_ids(self) -> None:
        p02_p15 = "P02_P15_PlayerViewModelキュー更新がBridgeへ反映されショート再生開始で通常キューがクリアされる"
        cases = [
            "testStandardAscii_123",
            "通常の日本語テスト名で動作を確認する",
            "M74_再生キューとOS連携が一致する",
            p02_p15,
            "保存処理（オフライン）が「失敗」時に維持される",
        ]
        for name in cases:
            self.assertEqual(name, sanitizer.sanitize_test_name(name))

    def test_distinguishes_multiple_japanese_failures_in_same_class(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            junit_dir = Path(tmp) / "junit"
            junit_dir.mkdir()
            (junit_dir / "TEST-Same.xml").write_text(
                """
                <testsuite name="Same" tests="3" failures="2" errors="0" skipped="0">
                  <testcase classname="com.example.QueueTest" name="先頭では次へだけ有効になる">
                    <failure message="dummy">trace</failure>
                  </testcase>
                  <testcase classname="com.example.QueueTest" name="末尾では前へだけ有効になる">
                    <failure message="dummy">trace</failure>
                  </testcase>
                  <testcase classname="com.example.QueueTest" name="成功するテスト"/>
                </testsuite>
                """.strip(),
                encoding="utf-8",
            )
            _, _, _, _, failed, _ = reporter.collect_junit_summary(junit_dir)

        self.assertEqual(2, len(failed))
        self.assertEqual("先頭では次へだけ有効になる", failed[0].test_name)
        self.assertEqual("末尾では前へだけ有効になる", failed[1].test_name)
        self.assertNotEqual(failed[0].test_name, failed[1].test_name)

    def test_handles_empty_and_overlong_names_with_stable_suffix(self) -> None:
        self.assertEqual("unknown-test", sanitizer.sanitize_test_name(""))
        self.assertEqual("unknown-test", sanitizer.sanitize_test_name("   "))
        self.assertEqual("unknown-test", sanitizer.sanitize_test_name(None))

        long_a = "長い日本語テスト名_" + ("あ" * 180) + "_甲"
        long_b = "長い日本語テスト名_" + ("あ" * 180) + "_乙"
        out_a1 = sanitizer.sanitize_test_name(long_a)
        out_a2 = sanitizer.sanitize_test_name(long_a)
        out_b = sanitizer.sanitize_test_name(long_b)

        self.assertLessEqual(len(out_a1), sanitizer.MAX_TEST_NAME_LEN)
        self.assertLessEqual(len(out_b), sanitizer.MAX_TEST_NAME_LEN)
        self.assertTrue(out_a1.startswith("長い日本語テスト名_"))
        self.assertEqual(out_a1, out_a2)
        self.assertNotEqual(out_a1, out_b)

    def test_redacts_control_bidi_markdown_html_shell_and_secrets_stably(self) -> None:
        unsafe_inputs = [
            "日本語\n改行あり",
            "日本語\tタブあり",
            "制御\x00文字",
            "方向制御\u202eテスト",
            "zero\u200bwidth",
            "markdown `code` <script>alert(1)</script>",
            "shell $(whoami); rm -rf /",
            "Cookie=dummy_cookie_value",
            "user_session=dummy_session_123",
            "Authorization Bearer dummy_token_abc",
            "api_key=dummy_api_key_999",
            "password=dummy_password",
            "https://example.invalid/watch?token=abc",
            "C:\\Users\\dummy\\secret\\file.txt",
            "/home/dummy/private.key",
        ]
        seen: dict[str, str] = {}
        for raw in unsafe_inputs:
            sanitized = sanitizer.sanitize_test_name(raw)
            sanitized_again = sanitizer.sanitize_test_name(raw)
            self.assertRegex(sanitized, REDACTED_TEST_RE, raw)
            self.assertEqual(sanitized, sanitized_again)
            seen[raw] = sanitized
        self.assertEqual(len(unsafe_inputs), len(set(seen.values())))

    def test_parameterized_test_strips_runtime_values_and_redacts_secrets(self) -> None:
        safe_param = sanitizer.sanitize_test_name("日本語テスト[実行時入力値=123]")
        self.assertTrue(safe_param.startswith("日本語テスト[param-"))
        self.assertNotIn("実行時入力値", safe_param)
        self.assertNotIn("123", safe_param)
        self.assertEqual(safe_param, sanitizer.sanitize_test_name("日本語テスト[実行時入力値=123]"))

        secret_param = sanitizer.sanitize_test_name("日本語テスト[user_session=dummy999]")
        self.assertRegex(secret_param, REDACTED_TEST_RE)
        self.assertNotIn("user_session", secret_param)
        self.assertNotIn("dummy999", secret_param)

    def test_json_and_markdown_contain_japanese_name_without_leaking_secrets(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp) / "repo"
            junit_dir = root / "junit"
            junit_dir.mkdir(parents=True)
            (junit_dir / "TEST-JP.xml").write_text(
                """
                <testsuite name="JP" tests="2" failures="2" errors="0" skipped="0">
                  <testcase classname="com.example.PlayerTest" name="P02_P15_PlayerViewModelキュー更新がBridgeへ反映されショート再生開始で通常キューがクリアされる">
                    <failure message="Bearer DUMMY_BEARER_123">DUMMY_STACK</failure>
                  </testcase>
                  <testcase classname="com.example.SecretTest" name="取得失敗_https://example.invalid?api_key=DUMMY_KEY">
                    <failure message="Cookie: DUMMY_COOKIE">DUMMY_TRACE</failure>
                  </testcase>
                </testsuite>
                """.strip(),
                encoding="utf-8",
            )
            out_dir = Path(tmp) / "out"
            rc = reporter.main(
                [
                    "--workflow", "android-ci",
                    "--check-kind", "gradle-verify",
                    "--status", "failure",
                    "--repo-root", str(root),
                    "--junit-dir", str(junit_dir),
                    "--outcome", "gradle_verify=failure",
                    "--output-dir", str(out_dir),
                ]
            )
            self.assertEqual(0, rc)
            raw_json = (out_dir / "summary.json").read_text(encoding="utf-8")
            raw_md = (out_dir / "summary.md").read_text(encoding="utf-8")
            parsed = json.loads(raw_json)

            self.assertIn("P02_P15_PlayerViewModelキュー更新がBridgeへ反映されショート再生開始で通常キューがクリアされる", raw_json)
            self.assertIn("P02_P15_PlayerViewModelキュー更新がBridgeへ反映されショート再生開始で通常キューがクリアされる", raw_md)
            self.assertRegex(parsed["failed_tests"][1]["test_name"], REDACTED_TEST_RE)
            for secret in ("DUMMY_BEARER_123", "DUMMY_STACK", "DUMMY_KEY", "DUMMY_COOKIE", "DUMMY_TRACE", "example.invalid"):
                self.assertNotIn(secret, raw_json)
                self.assertNotIn(secret, raw_md)


if __name__ == "__main__":
    unittest.main()
