"""CI ワークフロー方針と失敗時要約レポートの安全性回帰テスト。"""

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

import generate_ci_failure_report as reporter  # noqa: E402

ROOT = Path(__file__).resolve().parents[2]
WORKFLOW_DIR = ROOT / ".github" / "workflows"


def _load_workflow(name: str) -> dict:
    return yaml.safe_load((WORKFLOW_DIR / name).read_text(encoding="utf-8"))


def _trigger_section(workflow: dict) -> dict:
    return workflow.get("on") if "on" in workflow else workflow[True]


class CiPolicyTest(unittest.TestCase):
    def test_no_retry_loops_around_gradle_verification_or_release_build(self) -> None:
        for name in ("android-ci.yml", "release.yml"):
            text = (WORKFLOW_DIR / name).read_text(encoding="utf-8")
            self.assertNotIn("for attempt in 1 2 3", text, f"{name} に Gradle 全体の再試行が残っています")
            self.assertNotIn("連続で失敗しました", text)

    def test_timeouts_configured_for_all_workflows(self) -> None:
        android_ci = _load_workflow("android-ci.yml")
        docs_ci = _load_workflow("docs-ci.yml")
        release = _load_workflow("release.yml")

        self.assertEqual(45, android_ci["jobs"]["build"]["timeout-minutes"])
        self.assertEqual(10, docs_ci["jobs"]["documentation"]["timeout-minutes"])
        self.assertEqual(60, release["jobs"]["build"]["timeout-minutes"])
        self.assertEqual(15, release["jobs"]["publish"]["timeout-minutes"])

    def test_concurrency_isolated_and_release_never_auto_cancelled(self) -> None:
        android_ci = _load_workflow("android-ci.yml")
        docs_ci = _load_workflow("docs-ci.yml")
        release = _load_workflow("release.yml")

        for label, wf in (("android-ci.yml", android_ci), ("docs-ci.yml", docs_ci)):
            conc = wf["concurrency"]
            self.assertIn("github.workflow", conc["group"], label)
            self.assertIn("pull_request.number || github.ref", conc["group"], label)
            self.assertIs(True, conc["cancel-in-progress"], label)

        self.assertNotIn("concurrency", release)
        self.assertIs(False, release["jobs"]["publish"]["concurrency"]["cancel-in-progress"])
        self.assertIn("needs.build.outputs.tag", release["jobs"]["publish"]["concurrency"]["group"])

    def test_least_privilege_permissions_and_release_artifact_separation(self) -> None:
        android_ci = _load_workflow("android-ci.yml")
        docs_ci = _load_workflow("docs-ci.yml")
        release = _load_workflow("release.yml")

        self.assertEqual({"contents": "read"}, android_ci["permissions"])
        self.assertEqual({"contents": "read"}, docs_ci["permissions"])
        self.assertEqual({"contents": "read"}, release["permissions"])
        self.assertEqual({"contents": "write"}, release["jobs"]["publish"]["permissions"])

        build_steps = release["jobs"]["build"]["steps"]
        upload_names = [
            step["with"]["name"]
            for step in build_steps
            if str(step.get("uses", "")).startswith("actions/upload-artifact@")
        ]
        self.assertIn("signed-release-${{ github.run_id }}", upload_names)
        self.assertIn("release-failure-summary-${{ github.run_id }}", upload_names)
        self.assertNotEqual(upload_names[0], upload_names[1])

    def test_failure_report_steps_never_mask_original_failure(self) -> None:
        targets = [
            ("android-ci.yml", "build"),
            ("docs-ci.yml", "documentation"),
            ("release.yml", "build"),
        ]
        for wf_name, job_name in targets:
            steps = _load_workflow(wf_name)["jobs"][job_name]["steps"]
            report_steps = [
                s for s in steps
                if "要約レポート" in s.get("name", "")
            ]
            self.assertEqual(2, len(report_steps), f"{wf_name}:{job_name} のレポートステップ数")
            for step in report_steps:
                self.assertEqual("failure()", step.get("if"))
                self.assertIs(True, step.get("continue-on-error"))
                if "upload-artifact" in str(step.get("uses", "")):
                    self.assertEqual(7, step["with"]["retention-days"])
                    self.assertEqual("ignore", step["with"]["if-no-files-found"])
                    self.assertIn("runner.temp", step["with"]["path"])

    def test_path_filters_preserved_so_docs_do_not_trigger_android_ci(self) -> None:
        android_on = _trigger_section(_load_workflow("android-ci.yml"))
        docs_on = _trigger_section(_load_workflow("docs-ci.yml"))

        self.assertIn("app/**", android_on["push"]["paths"])
        self.assertIn("!app/**/EGM.md", android_on["push"]["paths"])
        self.assertNotIn("**", android_on["push"]["paths"])
        self.assertIn("doc/assets/social-preview.png", docs_on["push"]["paths-ignore"])
        self.assertIn(".gitignore", docs_on["push"]["paths-ignore"])
        self.assertIn("check_kotlin_boundaries.py", (WORKFLOW_DIR / "docs-ci.yml").read_text(encoding="utf-8"))
        self.assertIn("check_kotlin_boundaries.py", (WORKFLOW_DIR / "android-ci.yml").read_text(encoding="utf-8"))

    def test_python_dependency_setup_never_silently_skipped(self) -> None:
        docs_ci = _load_workflow("docs-ci.yml")
        steps = docs_ci["jobs"]["documentation"]["steps"]
        install_idx = next(
            i for i, s in enumerate(steps)
            if "requirements-ci.txt" in str(s.get("run", ""))
        )
        test_idx = next(
            i for i, s in enumerate(steps)
            if s.get("id") == "script_tests"
        )
        self.assertLess(install_idx, test_idx)
        self.assertNotIn("continue-on-error", steps[install_idx])
        self.assertIn("venv", steps[install_idx]["run"])

        release_text = (WORKFLOW_DIR / "release.yml").read_text(encoding="utf-8")
        self.assertIn("requirements-ci.txt", release_text)
        self.assertIn("venv", release_text)

    def test_setup_gradle_cache_is_read_only_for_prs_and_releases(self) -> None:
        android_ci = _load_workflow("android-ci.yml")
        release = _load_workflow("release.yml")

        android_setup = next(
            s for s in android_ci["jobs"]["build"]["steps"]
            if str(s.get("uses", "")).startswith("gradle/actions/setup-gradle@")
        )
        release_setup = next(
            s for s in release["jobs"]["build"]["steps"]
            if str(s.get("uses", "")).startswith("gradle/actions/setup-gradle@")
        )
        self.assertEqual("${{ github.event_name == 'pull_request' }}", android_setup["with"]["cache-read-only"])
        self.assertIs(True, release_setup["with"]["cache-read-only"])

    def test_release_publish_conditions_and_script_origin_preserved(self) -> None:
        release_text = (WORKFLOW_DIR / "release.yml").read_text(encoding="utf-8")
        self.assertIn("apksigner", release_text)
        self.assertIn("check_release_apk.py", release_text)
        self.assertIn("GITHUB_WORKFLOW_SHA", release_text)
        self.assertIn("generate_ci_failure_report.py ci_report_sanitizer.py ci_report_collector.py", release_text)
        self.assertIn("contents/.github/scripts/$script_name?ref=$GITHUB_WORKFLOW_SHA", release_text)
        self.assertIn('python3 -I "$REPORT_SCRIPT_DIR/generate_ci_failure_report.py"', release_text)
        self.assertIn("--verify-tag", release_text)

    def test_release_mapping_archive_isolation_and_fail_closed(self) -> None:
        release = _load_workflow("release.yml")
        self.assertNotIn("MAPPINGS_GITHUB_TOKEN", str(release.get("env", {})))
        build_job = release["jobs"]["build"]
        self.assertNotIn("MAPPINGS_GITHUB_TOKEN", str(build_job.get("env", {})))
        self.assertNotIn("MAPPINGS_GITHUB_TOKEN", str(release["jobs"]["publish"]))
        steps = build_job["steps"]
        archive_steps = [s for s in steps if s.get("id") == "mapping_archive"]
        self.assertEqual(1, len(archive_steps))
        archive_step = archive_steps[0]
        self.assertNotIn("continue-on-error", archive_step)
        self.assertNotEqual("failure()", archive_step.get("if"))
        self.assertEqual("${{ secrets.MAPPINGS_GITHUB_TOKEN }}", archive_step["env"]["MAPPINGS_GITHUB_TOKEN"])
        self.assertEqual("${{ vars.MAPPINGS_REPOSITORY }}", archive_step["env"]["MAPPINGS_REPOSITORY"])
        self.assertEqual("${{ github.repository_owner }}", archive_step["env"]["MAPPINGS_EXPECTED_OWNER"])
        for step in steps:
            if step.get("id") != "mapping_archive":
                self.assertNotIn("MAPPINGS_GITHUB_TOKEN", str(step.get("env", {})))
                self.assertNotIn("secrets.MAPPINGS_GITHUB_TOKEN", str(step))
        archive_idx = steps.index(archive_step)
        signed_upload_idx = next(
            i for i, s in enumerate(steps)
            if str(s.get("uses", "")).startswith("actions/upload-artifact@")
            and "signed-release-" in s["with"]["name"]
        )
        self.assertLess(archive_idx, signed_upload_idx)
        for step in steps:
            if str(step.get("uses", "")).startswith("actions/upload-artifact@"):
                self.assertNotIn("r8_mapping", str(step["with"]["path"]))
        cleanup = next(s for s in steps if "R8 mapping 一時ファイル" in s.get("name", ""))
        self.assertEqual("always()", cleanup.get("if"))
        self.assertIn("r8_mapping_bundle", cleanup.get("run", ""))
        raw = (WORKFLOW_DIR / "release.yml").read_text(encoding="utf-8")
        self.assertIn("r8_mapping_archive.py upload_r8_mapping.py", raw)
        self.assertIn('python3 -I "$RUNNER_TEMP/r8_mapping/r8_mapping_archive.py"', raw)
        self.assertIn('python3 -I "$RUNNER_TEMP/r8_mapping/upload_r8_mapping.py"', raw)
        self.assertIn("--outcome \"mapping_archive=${OUTCOME_MAPPING_ARCHIVE}\"", raw)

    def test_failure_report_redacts_secrets_paths_and_raw_messages(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp) / "repo"
            junit_dir = root / "app/build/test-results/testDebugUnitTest"
            junit_dir.mkdir(parents=True)
            (junit_dir / "TEST-Sample.xml").write_text(
                """
                <testsuite name="Sample" tests="2" failures="1" errors="0" skipped="1">
                  <testcase classname="com.example.SafeTest" name="testCookieLeak_user_session=abc">
                    <failure message="SECRET_TOKEN=xyz123 /home/alice/secret">STACKTRACE_DO_NOT_LEAK</failure>
                  </testcase>
                  <testcase classname="com.example.NormalTest" name="testOk"/>
                </testsuite>
                """.strip(),
                encoding="utf-8",
            )
            lint_xml = root / "app/build/reports/lint-results-debug.xml"
            lint_xml.parent.mkdir(parents=True)
            lint_xml.write_text(
                f"""
                <issues>
                  <issue id="HardcodedText" severity="Error" message="DO_NOT_LEAK_MSG">
                    <location file="C:\\Users\\alice\\repo\\app\\src\\main\\java\\Foo.kt" line="42"/>
                  </issue>
                  <issue id="Traversal" severity="Warning">
                    <location file="../../etc/passwd" line="1"/>
                  </issue>
                </issues>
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
                    "--lint-xml", str(lint_xml),
                    "--outcome", "gradle_verify=failure",
                    "--output-dir", str(out_dir),
                ]
            )
            self.assertEqual(0, rc)
            raw_json = (out_dir / "summary.json").read_text(encoding="utf-8")
            raw_md = (out_dir / "summary.md").read_text(encoding="utf-8")
            parsed = json.loads(raw_json)

            for secret in ("SECRET_TOKEN", "STACKTRACE_DO_NOT_LEAK", "DO_NOT_LEAK_MSG", "user_session=abc", "C:\\Users\\alice", "etc/passwd"):
                self.assertNotIn(secret, raw_json)
                self.assertNotIn(secret, raw_md)

            self.assertEqual(2, parsed["junit_tests"])
            self.assertEqual(1, parsed["junit_failures"])
            self.assertRegex(parsed["failed_tests"][0]["test_name"], r"^redacted-test-[0-9a-f]{12}$")
            self.assertEqual("app/src/main/java/Foo.kt", parsed["lint_issues"][0]["file"])
            self.assertEqual(42, parsed["lint_issues"][0]["line"])
            self.assertEqual("redacted-path", parsed["lint_issues"][1]["file"])


if __name__ == "__main__":
    unittest.main()
