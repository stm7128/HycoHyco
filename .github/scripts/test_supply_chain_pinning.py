from pathlib import Path
import re
import unittest

ROOT = Path(__file__).resolve().parents[2]
USES_RE = re.compile(r"^\s*(?:-\s*)?uses:\s*([^\s#]+)")
SHA_PIN_RE = re.compile(r"^[^@\s]+@[0-9a-f]{40}$")
SHA256_PROP_RE = re.compile(r"^distributionSha256Sum=([0-9a-f]{64})$", re.MULTILINE)


class SupplyChainPinningTest(unittest.TestCase):
    def test_workflows_pin_external_actions_to_full_commit_sha(self) -> None:
        workflow_dir = ROOT / ".github" / "workflows"
        workflows = sorted(workflow_dir.glob("*.yml"))
        self.assertGreater(len(workflows), 0)

        for wf in workflows:
            for line_no, line in enumerate(wf.read_text(encoding="utf-8").splitlines(), start=1):
                match = USES_RE.match(line)
                if not match:
                    continue
                action_ref = match.group(1)
                if action_ref.startswith("./"):
                    continue
                self.assertRegex(
                    action_ref,
                    SHA_PIN_RE,
                    f"{wf.name}:{line_no} の外部 Action は 40 桁 SHA で固定してください: {action_ref}",
                )

    def test_gradle_wrapper_pins_distribution_sha256(self) -> None:
        wrapper_props = ROOT / "gradle" / "wrapper" / "gradle-wrapper.properties"
        content = wrapper_props.read_text(encoding="utf-8")
        match = SHA256_PROP_RE.search(content)
        self.assertIsNotNone(match, "gradle-wrapper.properties に 64 桁の distributionSha256Sum が必要です")


if __name__ == "__main__":
    unittest.main()
