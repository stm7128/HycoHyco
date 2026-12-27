"""公開文書の参照、コード例、EGM 配置検査の回帰テスト。"""

import subprocess
import tempfile
import unittest
from pathlib import Path

from check_documentation import KOTLIN_ROOT, REQUIRED, is_document, tracked_files, validate


class DocumentationTest(unittest.TestCase):
    def check(self, overview="", extras=()):
        return validate(
            REQUIRED.union(extras),
            {"doc/00_overview.md": overview},
        )

    def test_相対リンクと画像とフォルダと見出し付きリンク(self):
        text = """[入口](../README.md#ビルド) [検証](development/)
![画像](assets/a%20b.png)
<img src="assets/a%20b.png">
[説明]: <assets/a b.png>
"""
        self.assertEqual([], self.check(overview=text, extras={"doc/assets/a b.png"}))

    def test_削除と大文字小文字違いを行番号で報告(self):
        errors = self.check(overview='[旧版](old.md)\n<a href="../Readme.md">概要</a>')
        self.assertEqual(2, len(errors))
        self.assertIn("00_overview.md:1", errors[0])
        self.assertIn("00_overview.md:2", errors[1])

    def test_ローカル限定ファイルと未ステージの削除(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            subprocess.run(["git", "init", "-q"], cwd=root, check=True)
            old = root / "old.md"
            old.write_text("記録", encoding="utf-8")
            subprocess.run(["git", "add", "old.md"], cwd=root, check=True)
            self.assertIn("old.md", tracked_files(root))
            old.unlink()
            (root / "local.md").write_text("手元の計画", encoding="utf-8")
            self.assertEqual(set(), tracked_files(root))
            errors = self.check(overview="[計画](../local.md)", extras=tracked_files(root))
            self.assertEqual(1, len(errors))

    def test_コード例と外部参照は無視(self):
        text = """[外部](https://example.org/) [節](#概要) `[例](old.md)`
````markdown
```
[例](old.md)
````
~~~python
[例](old.md)
~~~
    [例](old.md)
"""
        self.assertEqual([], self.check(overview=text))

    def test_本体KotlinパッケージにEGMがあることを検査(self):
        files = {
            KOTLIN_ROOT + "ui/Item.kt",
            KOTLIN_ROOT + "ui/EGM.md",
            KOTLIN_ROOT + "data/Item.kt",
        }
        errors = self.check(extras=files)
        self.assertEqual(1, len(errors))
        self.assertIn("data/EGM.md", errors[0])
        files.add(KOTLIN_ROOT + "data/EGM.md")
        self.assertEqual([], self.check(extras=files))

    def test_対象文書と過去資料を分ける(self):
        for name in ("app/src/main/EGM.md", "doc/flows/example.md", "doc/development/test.md"):
            self.assertTrue(is_document(name))
        for name in ("doc/93_local.md", "doc/m66_review_remediation.md", "doc/releases/v1.6.0.md"):
            self.assertFalse(is_document(name))

    def test_必須文書自体の削除(self):
        errors = validate(REQUIRED - {"doc/00_overview.md"}, {})
        self.assertEqual(1, len(errors))
        self.assertIn("doc/00_overview.md", errors[0])


if __name__ == "__main__":
    unittest.main()
