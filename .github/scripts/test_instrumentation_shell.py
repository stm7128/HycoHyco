"""手動 AndroidTest のシェルを実 SDK や端末なしで検査する。"""

import os
from pathlib import Path
import shutil
import subprocess
import unittest

import yaml

WORKFLOW = Path(__file__).resolve().parents[1] / "workflows/android-instrumentation.yml"


def find_bash():
    if os.name != "nt":
        return shutil.which("bash")
    git = shutil.which("git")
    if git:
        root = Path(git).resolve().parents[1]
        for name in ("bin/bash.exe", "usr/bin/bash.exe", "usr/bin/sh.exe"):
            if (root / name).is_file():
                return str(root / name)
    return None


class InstrumentationShellTest(unittest.TestCase):
    def setUp(self):
        steps = yaml.safe_load(WORKFLOW.read_text(encoding="utf-8"))["jobs"]["instrumentation"]["steps"]
        self.steps = {step["id"]: step for step in steps if "id" in step}

    def test_boot_is_bounded(self):
        boot = self.steps["emulator_boot"]
        self.assertLessEqual(boot["timeout-minutes"], 7)
        calls = [line for line in boot["run"].splitlines() if '"$ADB" -s' in line]
        self.assertGreaterEqual(len(calls), 3)
        for line in calls:
            self.assertIn('timeout 10s "$ADB" -s', line)

    def test_stage_file_contains_only_the_value_passed_to_summary(self):
        run = self.steps["run_tests"]["run"]
        before, after = run.split(":app:connectedDebugAndroidTest")
        self.assertIn(r"printf 'instrumentation-run\n'", before)
        self.assertIn(r"printf 'completed\n'", after)
        self.assertIn('--stage "$STAGE"', self.steps["summarize"]["run"])

    def test_license_pipeline_preserves_sdkmanager_status(self):
        bash = find_bash()
        if not bash:
            self.skipTest("Bash がありません")
        run = self.steps["sdk_setup"]["run"]
        script = run[run.index("set +e"):run.index("sdkmanager --install")]
        # Windows の yes は SIGPIPE の終了値が異なるため両側を関数で模擬する。
        for producer, sdk, expected in ((0, 0, 0), (141, 0, 0), (141, 7, 1), (2, 0, 1)):
            with self.subTest(producer=producer, sdk=sdk):
                stub = (
                    f"yes() {{ echo y; return {producer}; }}\n"
                    f"sdkmanager() {{ read -r answer; return {sdk}; }}\n"
                )
                result = subprocess.run(
                    [bash, "-eo", "pipefail", "-c", stub + script],
                    capture_output=True, timeout=10,
                )
                self.assertEqual(result.returncode, expected, result.stderr)
