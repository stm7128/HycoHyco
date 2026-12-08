# リリースノート運用ガイド (`doc/releases/`)

## 1. ファイル配置と反映仕組み
- 各リリース用の Markdown を `doc/releases/<tag>.md`（例: `doc/releases/v1.3.3.md`）として配置します。
- `.github/workflows/release.yml` により、タグ Push 時に該当ファイルの本文・GitHub 自動生成ノート・Issue 導線フッターが結合されて GitHub Releases へ公開されます。

## 2. `<!-- hyco-update:{...} -->` 埋め込み JSON 仕様
ファイル末尾に HTML コメント形式で 1 行 JSON を埋め込むと、アプリ内アップデート案内シート（`AppUpdateSheet`）が構造化カードとして描画します（`ReleaseNotesParser`）。

- `important` (`Boolean`): `true` の場合、シートヘッダーに「推奨更新」バッジを表示します。
- `notice` (`String`): 空でない場合、タイムライン最上部に案内カードを表示します。
- `features` / `fixes` / `improvements` (`List<String>`): 「新機能」「修正」「最適化・改善」カードに箇条書き表示します。

## 3. 継続運用ルール：`v1.3.x` 期間中の Keystore 更新推奨告知
- **`v1.4.0` に到達するまでの `v1.3.x` 各リリース**では、`v1.3.0` で導入した認証情報の Android Keystore 暗号化保護およびセキュリティ強化を `v1.2.x` 以前の利用者へ周知するため、以下を継続記載してください：
  1. 本文先頭の `> [!IMPORTANT]` 枠による更新推奨とデータ自動移行（再ログイン不要）の案内
  2. `hyco-update` JSON 内の `"important": true` および `"notice"` への簡潔な更新推奨メッセージ
