from pathlib import Path
import re
import unittest

import yaml

ROOT = Path(__file__).resolve().parents[2]
USES_RE = re.compile(r"^\s*(?:-\s*)?uses:\s*([^\s#]+)(?:\s*#\s*(\S+))?")
SHA_PIN_RE = re.compile(r"^[^@\s]+@[0-9a-f]{40}$")
VERSION_COMMENT_RE = re.compile(r"^v\d+\.\d+\.\d+(?:[-+][0-9A-Za-z.-]+)?$")
SHA256_PROP_RE = re.compile(r"^distributionSha256Sum=([0-9a-f]{64})$", re.MULTILINE)


class SupplyChainPinningTest(unittest.TestCase):
    def test_workflows_pin_external_actions_to_full_commit_sha(self) -> None:
        workflow_dir = ROOT / ".github" / "workflows"
        workflows = sorted(list(workflow_dir.glob("*.yml")) + list(workflow_dir.glob("*.yaml")))
        self.assertGreater(len(workflows), 0)

        for wf in workflows:
            text = wf.read_text(encoding="utf-8")
            self.assertNotIn("pull_request_target", text, f"{wf.name} で pull_request_target は使用禁止")
            for line_no, line in enumerate(text.splitlines(), start=1):
                match = USES_RE.match(line)
                if not match:
                    continue
                action_ref, version_comment = match.group(1), match.group(2)
                if action_ref.startswith("./"):
                    continue
                self.assertRegex(
                    action_ref,
                    SHA_PIN_RE,
                    f"{wf.name}:{line_no} の外部 Action は 40 桁 SHA で固定してください: {action_ref}",
                )
                self.assertIsNotNone(
                    version_comment,
                    f"{wf.name}:{line_no} の外部 Action にバージョンコメント (# vX.Y.Z) を付けてください",
                )
                self.assertRegex(
                    version_comment,
                    VERSION_COMMENT_RE,
                    f"{wf.name}:{line_no} のバージョンコメント形式が不正です: {version_comment}",
                )

    def test_gradle_wrapper_pins_distribution_sha256(self) -> None:
        wrapper_props = ROOT / "gradle" / "wrapper" / "gradle-wrapper.properties"
        content = wrapper_props.read_text(encoding="utf-8")
        match = SHA256_PROP_RE.search(content)
        self.assertIsNotNone(match, "gradle-wrapper.properties に 64 桁の distributionSha256Sum が必要です")

    def test_dependabot_config_policy(self) -> None:
        cfg_path = ROOT / ".github" / "dependabot.yml"
        self.assertTrue(cfg_path.is_file(), ".github/dependabot.yml が必要です")
        data = yaml.safe_load(cfg_path.read_text(encoding="utf-8"))
        self.assertEqual(2, data["version"])

        updates = {entry["package-ecosystem"]: entry for entry in data["updates"]}
        self.assertEqual({"gradle", "github-actions"}, set(updates.keys()))

        for ecosystem, entry in updates.items():
            self.assertEqual("/", entry["directory"], ecosystem)
            self.assertEqual("weekly", entry["schedule"]["interval"], ecosystem)
            self.assertEqual(2, entry["open-pull-requests-limit"], ecosystem)
            self.assertGreater(len(entry.get("groups", {})), 0, ecosystem)
            for group_name, group_cfg in entry["groups"].items():
                self.assertEqual(
                    {"minor", "patch"},
                    set(group_cfg.get("update-types", [])),
                    f"{ecosystem}.{group_name} はメジャー更新を個別確認のため除外してください",
                )

        raw = cfg_path.read_text(encoding="utf-8").lower()
        self.assertNotIn("auto-merge", raw)
        self.assertNotIn("automerge", raw)


if __name__ == "__main__":
    unittest.main()
