"""公開文書の参照、コード例、ソース索引の回帰テスト。"""

import subprocess
import tempfile
import unittest
from pathlib import Path

from check_documentation import GUIDE, KOTLIN_ROOT, REQUIRED, is_document, tracked_files, validate


class DocumentationTest(unittest.TestCase):
    def check(self, guide="", overview="", extras=()):
        return validate(
            REQUIRED.union(extras),
            {GUIDE: guide, "doc/00_overview.md": overview},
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

    def test_同じ名前でも異なるディレクトリのソースを区別(self):
        files = {KOTLIN_ROOT + sub + "/Item.kt" for sub in ("ui", "data")}
        guide = "### 画面 (`ui/`)\n| `Item.kt` | 表示 |\n"
        errors = self.check(guide, extras=files)
        self.assertEqual(1, len(errors))
        self.assertIn("data/Item.kt", errors[0])
        guide += "### 通信 (`data/`)\n| `Item.kt` | 通信 |"
        self.assertEqual([], self.check(guide, extras=files))

    def test_複数フォルダと小見出し(self):
        guide = "### 共通 (`ui/`, `di/`)\n#### 部品\n| `ui/Button.kt` | ボタン |"
        self.assertEqual([], self.check(guide, extras={KOTLIN_ROOT + "ui/Button.kt"}))

    def test_古い行と重複と本文にしかないファイル名(self):
        guide = "| `Old.kt` | New.kt に移動 |\n| `Old.kt` | 重複 |"
        errors = self.check(guide, extras={KOTLIN_ROOT + "New.kt"})
        self.assertEqual(4, len(errors))
        self.assertIn("重複", errors[1])
        self.assertIn("New.kt", errors[-1])

    def test_見本の表は索引に数えない(self):
        self.assertEqual([], self.check("```markdown\n| `Old.kt` | 例 |\n```"))

    def test_対象文書と過去資料を分ける(self):
        for name in ("app/src/main/EGM.md", "doc/flows/example.md", "doc/development/test.md"):
            self.assertTrue(is_document(name))
        for name in ("doc/93_local.md", "doc/m66_review_remediation.md", "doc/releases/v1.6.0.md"):
            self.assertFalse(is_document(name))

    def test_必須文書自体の削除(self):
        errors = validate(REQUIRED - {GUIDE}, {})
        self.assertEqual(1, len(errors))
        self.assertIn(GUIDE, errors[0])


if __name__ == "__main__":
    unittest.main()
