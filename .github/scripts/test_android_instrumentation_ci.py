"""手動 AndroidTest CI ワークフローと結果検証スクリプトの回帰テスト。"""

from __future__ import annotations

import json
from pathlib import Path
import sys
import tempfile
import unittest

import yaml

SCRIPT_DIR = Path(__file__).resolve().parent
if str(SCRIPT_DIR) not in sys.path:
    sys.path.insert(0, str(SCRIPT_DIR))

import summarize_instrumentation_results as inst_summary  # noqa: E402

ROOT = Path(__file__).resolve().parents[2]
WORKFLOW_DIR = ROOT / ".github" / "workflows"

REQUIRED_CLASSES = [
    "com.github.stm7128.hycohyco.data.local.db.HycoDatabaseMigrationsAndroidTest",
    "com.github.stm7128.hycohyco.data.local.AuthSessionCipherAndroidTest",
    "com.github.stm7128.hycohyco.player.service.HycoPlaybackServiceMediaControllerAndroidTest",
    "com.github.stm7128.hycohyco.di.KoinGraphAndroidTest",
]


def _load_workflow(name: str) -> dict:
    return yaml.safe_load((WORKFLOW_DIR / name).read_text(encoding="utf-8"))


def _trigger_section(workflow: dict) -> dict:
    return workflow.get("on") if "on" in workflow else workflow[True]


class AndroidInstrumentationCiPolicyTest(unittest.TestCase):
    def test_manual_workflow_is_workflow_dispatch_only_with_strict_limits(self) -> None:
        wf_path = WORKFLOW_DIR / "android-instrumentation.yml"
        self.assertTrue(wf_path.is_file(), "android-instrumentation.yml が必要です")
        wf = _load_workflow("android-instrumentation.yml")
        raw = wf_path.read_text(encoding="utf-8")

        triggers = _trigger_section(wf)
        self.assertEqual(["workflow_dispatch"], list(triggers.keys()))
        self.assertIsNone(triggers["workflow_dispatch"])
        for forbidden in ("push", "pull_request", "schedule", "release", "workflow_run"):
            self.assertNotIn(forbidden, triggers)

        self.assertEqual({"contents": "read"}, wf["permissions"])
        self.assertNotIn("secrets.", raw)
        self.assertNotIn("for attempt in", raw)
        self.assertNotIn("workflow_call", triggers)

        job = wf["jobs"]["instrumentation"]
        self.assertEqual("ubuntu-latest", job["runs-on"])
        self.assertEqual(30, job["timeout-minutes"])

        steps = job["steps"]
        checkout = next(s for s in steps if str(s.get("uses", "")).startswith("actions/checkout@"))
        self.assertIs(False, checkout["with"]["persist-credentials"])

        setup_gradle = next(
            s for s in steps if str(s.get("uses", "")).startswith("gradle/actions/setup-gradle@")
        )
        self.assertIs(True, setup_gradle["with"]["cache-read-only"])

        upload = next(
            s for s in steps if str(s.get("uses", "")).startswith("actions/upload-artifact@")
        )
        self.assertEqual(7, upload["with"]["retention-days"])
        self.assertIn("android-instrumentation-summary", upload["with"]["path"])
        self.assertIs(True, upload["continue-on-error"])

        cleanup = next(s for s in steps if "AVD" in s.get("name", "") and "削除" in s.get("name", ""))
        self.assertEqual("always()", cleanup.get("if"))
        self.assertLessEqual(cleanup.get("timeout-minutes", 99), 5)

        classes_env = wf["env"]["TARGET_TEST_CLASSES"]
        for cls in REQUIRED_CLASSES:
            self.assertIn(cls, classes_env)

    def test_normal_android_ci_assembles_android_test_apk_without_emulator(self) -> None:
        wf_text = (WORKFLOW_DIR / "android-ci.yml").read_text(encoding="utf-8")
        self.assertIn(":app:assembleDebugAndroidTest", wf_text)
        self.assertNotIn("connectedDebugAndroidTest", wf_text)
        self.assertNotIn("emulator", wf_text.lower())
        self.assertNotIn("avdmanager", wf_text)

    def test_summary_rejects_missing_corrupt_zero_skipped_and_missing_required(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            base = Path(tmp)
            out = base / "out"

            # 結果ディレクトリ不在
            summary, rc = inst_summary.collect_instrumentation_summary(
                base / "absent", REQUIRED_CLASSES, "completed", "34", "img"
            )
            self.assertEqual(1, rc)
            self.assertIn("results_dir_missing", summary.reasons)

            # XML 0件
            empty_dir = base / "empty"
            empty_dir.mkdir()
            summary, rc = inst_summary.collect_instrumentation_summary(
                empty_dir, REQUIRED_CLASSES, "completed", "34", "img"
            )
            self.assertEqual(1, rc)
            self.assertIn("no_xml_files", summary.reasons)

            # XML 破損
            corrupt_dir = base / "corrupt"
            corrupt_dir.mkdir()
            (corrupt_dir / "TEST-broken.xml").write_text("<testsuite><unclosed>", encoding="utf-8")
            summary, rc = inst_summary.collect_instrumentation_summary(
                corrupt_dir, REQUIRED_CLASSES, "completed", "34", "img"
            )
            self.assertEqual(1, rc)
            self.assertIn("corrupt_xml", summary.reasons)

            # テスト0件
            zero_dir = base / "zero"
            zero_dir.mkdir()
            (zero_dir / "TEST-zero.xml").write_text('<testsuite name="empty" tests="0"/>', encoding="utf-8")
            summary, rc = inst_summary.collect_instrumentation_summary(
                zero_dir, REQUIRED_CLASSES, "completed", "34", "img"
            )
            self.assertEqual(1, rc)
            self.assertIn("zero_tests", summary.reasons)

            # 全件スキップ
            skip_dir = base / "skip"
            skip_dir.mkdir()
            (skip_dir / "TEST-skip.xml").write_text(
                f'<testsuite><testcase classname="{REQUIRED_CLASSES[0]}" name="s"><skipped/></testcase></testsuite>',
                encoding="utf-8",
            )
            summary, rc = inst_summary.collect_instrumentation_summary(
                skip_dir, REQUIRED_CLASSES, "completed", "34", "img"
            )
            self.assertEqual(1, rc)
            self.assertIn("all_skipped", summary.reasons)
            self.assertEqual(len(REQUIRED_CLASSES), len(summary.missing_required_classes))

            # 必須クラス1つ欠落
            partial_dir = base / "partial"
            partial_dir.mkdir()
            (partial_dir / "TEST-p.xml").write_text(
                "<testsuite>"
                f'<testcase classname="{REQUIRED_CLASSES[0]}" name="t1"/>'
                f'<testcase classname="{REQUIRED_CLASSES[1]}" name="t2"/>'
                "</testsuite>",
                encoding="utf-8",
            )
            summary, rc = inst_summary.collect_instrumentation_summary(
                partial_dir, REQUIRED_CLASSES, "completed", "34", "img"
            )
            self.assertEqual(1, rc)
            self.assertIn("missing_required_classes", summary.reasons)
            self.assertEqual(REQUIRED_CLASSES[2:], summary.missing_required_classes)

            # 起動失敗段階は成功扱いにならない
            summary, rc = inst_summary.collect_instrumentation_summary(
                empty_dir, REQUIRED_CLASSES, "emulator-boot", "34", "img"
            )
            self.assertEqual(1, rc)
            self.assertIn("incomplete_stage", summary.reasons)

            # CLI 経由の失敗と機密除去
            fail_dir = base / "fail"
            fail_dir.mkdir()
            (fail_dir / "TEST-fail.xml").write_text(
                "<testsuite>"
                f'<testcase classname="{REQUIRED_CLASSES[0]}" name="日本語テスト成功"/>'
                f'<testcase classname="{REQUIRED_CLASSES[1]}" name="user_session=secret_val">'
                '<failure message="RAW_SECRET_ERROR">STACKTRACE_LINE</failure></testcase>'
                f'<testcase classname="{REQUIRED_CLASSES[2]}" name="ok"/>'
                f'<testcase classname="{REQUIRED_CLASSES[3]}" name="koin"/>'
                "</testsuite>",
                encoding="utf-8",
            )
            rc = inst_summary.main(
                [
                    "--results-dir", str(fail_dir),
                    "--required-class", REQUIRED_CLASSES[0],
                    "--required-class", REQUIRED_CLASSES[1],
                    "--required-class", REQUIRED_CLASSES[2],
                    "--required-class", REQUIRED_CLASSES[3],
                    "--stage", "completed",
                    "--api-level", "34",
                    "--system-image", "system-images;android-34;google_apis;x86_64",
                    "--boot-duration-sec", "45",
                    "--test-duration-sec", "60",
                    "--total-duration-sec", "180",
                    "--output-dir", str(out),
                ]
            )
            self.assertEqual(1, rc)
            raw_json = (out / "summary.json").read_text(encoding="utf-8")
            raw_md = (out / "summary.md").read_text(encoding="utf-8")
            for secret in ("RAW_SECRET_ERROR", "STACKTRACE_LINE", "secret_val"):
                self.assertNotIn(secret, raw_json)
                self.assertNotIn(secret, raw_md)
            parsed = json.loads(raw_json)
            self.assertEqual(4, parsed["total_tests"])
            self.assertEqual(1, parsed["failed_tests_count"])
            self.assertRegex(parsed["failed_tests"][0]["test_name"], r"^redacted-test-[0-9a-f]{12}$")

    def test_summary_passes_when_all_required_classes_executed_and_passed(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            res_dir = Path(tmp) / "res"
            res_dir.mkdir()
            (res_dir / "TEST-all.xml").write_text(
                "<testsuite>"
                f'<testcase classname="{REQUIRED_CLASSES[0]}" name="移行成功"/>'
                f'<testcase classname="{REQUIRED_CLASSES[1]}" name="暗号化往復"/>'
                f'<testcase classname="{REQUIRED_CLASSES[2]}" name="MediaController成功"/>'
                f'<testcase classname="{REQUIRED_CLASSES[3]}" name="Koin解決成功"/>'
                "</testsuite>",
                encoding="utf-8",
            )
            summary, rc = inst_summary.collect_instrumentation_summary(
                res_dir, REQUIRED_CLASSES, "completed", "34", "system-images;android-34;google_apis;x86_64", 40, 50, 150
            )
            self.assertEqual(0, rc)
            self.assertEqual("success", summary.status)
            self.assertEqual(4, summary.passed_tests)
            self.assertEqual([], summary.reasons)
            self.assertEqual([], summary.missing_required_classes)

    def test_summary_requires_completed_stage_and_validates_suite_counts(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            res_dir = Path(tmp)
            cases = "".join(f'<testcase classname="{cls}" name="ok"/>' for cls in REQUIRED_CLASSES)
            (res_dir / "TEST-ok.xml").write_text(
                f'<testsuite tests="4" failures="0" errors="0" skipped="0">{cases}</testsuite>', encoding="utf-8"
            )
            summary, rc = inst_summary.collect_instrumentation_summary(
                res_dir, REQUIRED_CLASSES, "completed", "34", "img"
            )
            self.assertEqual(0, rc)
            self.assertEqual("success", summary.status)

            summary, rc = inst_summary.collect_instrumentation_summary(
                res_dir, REQUIRED_CLASSES, "instrumentation-run", "34", "img"
            )
            self.assertEqual(1, rc)
            self.assertIn("incomplete_stage", summary.reasons)
            self.assertEqual(4, summary.total_tests)

            (res_dir / "TEST-ok.xml").write_text(
                f'<testsuite tests="5" failures="0" errors="0" skipped="0">{cases}</testsuite>', encoding="utf-8"
            )
            summary, rc = inst_summary.collect_instrumentation_summary(
                res_dir, REQUIRED_CLASSES, "completed", "34", "img"
            )
            self.assertEqual(1, rc)
            self.assertIn("suite_count_mismatch", summary.reasons)
            self.assertEqual(4, summary.total_tests)
            for attr in ("failures", "errors", "skipped"):
                with self.subTest(attr=attr):
                    (res_dir / "TEST-ok.xml").write_text(
                        f'<testsuite {attr}="1">{cases}</testsuite>', encoding="utf-8"
                    )
                    summary, rc = inst_summary.collect_instrumentation_summary(
                        res_dir, REQUIRED_CLASSES, "completed", "34", "img"
                    )
                    self.assertEqual(1, rc)
                    self.assertIn("suite_count_mismatch", summary.reasons)


if __name__ == "__main__":
    unittest.main()
