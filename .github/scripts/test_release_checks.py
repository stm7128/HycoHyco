import re
import unittest
from pathlib import Path
from xml.etree import ElementTree

from check_release_apk import PACKAGE, validate_release

ROOT = Path(__file__).resolve().parents[2]


class ReleaseChecks(unittest.TestCase):
    def test_過去タグに検証スクリプトがなくてもワークフローの版で照合する(self):
        workflow = (ROOT / ".github/workflows/release.yml").read_text("utf-8")
        source = "contents/.github/scripts/check_release_apk.py?ref=$GITHUB_WORKFLOW_SHA"
        self.assertLess(workflow.index(source), workflow.index("uses: actions/checkout@"))
        self.assertIn('> "$RUNNER_TEMP/check_release_apk.py"', workflow)
        self.assertIn('python3 -I "$RUNNER_TEMP/check_release_apk.py" "$TAG"', workflow)
        self.assertNotIn("python3 .github/scripts/check_release_apk.py", workflow)

    def test_タグと実際の配布対象を比較する(self):
        output = dict(versionCode=21, versionName="1.9.0", outputFile="app-release.apk")
        metadata = dict(applicationId=PACKAGE, variantName="release", elements=[output])
        line = f"package: name='{PACKAGE}' versionCode='21' versionName='1.9.0'"
        validate_release("v1.9.0", line, metadata)
        for tag, apk in [
            ("v2.0.0", line), ("v1.9.0", ""), ("v1.9.0", line.replace("21", "20")),
            ("v1.9.0", line.replace(PACKAGE, PACKAGE + ".debug")),
        ]:
            with self.subTest(tag=tag, apk=apk), self.assertRaises(ValueError):
                validate_release(tag, apk, metadata)

    def test_特権依存の配布元と検証対象を固定する(self):
        settings = (ROOT / "settings.gradle.kts").read_text("utf-8")
        self.assertRegex(settings, r'Shevery-API/[0-9a-f]{40}"')
        catalog = (ROOT / "gradle/libs.versions.toml").read_text("utf-8")
        version = re.search(r'^shevery = "(.+)"', catalog, re.M).group(1)
        tree = ElementTree.parse(ROOT / "gradle/verification-metadata.xml")
        group = "com.hamondev.shevery.api"
        for rule in tree.findall(".//{*}trusted-artifacts/{*}trust"):
            self.assertIsNone(re.fullmatch(rule.get("group", ".*"), group))
        for module in ("api", "provider", "aidl", "shared"):
            path = f".//{{*}}component[@group='{group}'][@name='{module}'][@version='{version}']"
            for ext in ("aar", "pom", "module"):
                key = f"{module}-{version}.{ext}"
                digest = tree.find(f"{path}/{{*}}artifact[@name='{key}']/{{*}}sha256")
                self.assertIsNotNone(digest, key)
                self.assertRegex(digest.get("value"), r"^[0-9a-f]{64}$")
