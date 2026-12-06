# debug

## Overview
`debug` ビルドタイプ（`applicationIdSuffix = ".debug"`）専用のオーバーライドソースセット。リリース版と同一端末へ共存インストールした際にホーム画面やウィジェット一覧で識別できるよう表示名リソースを提供する。

## Subdirectories & Boundaries
- `res/values/strings.xml` — デバッグビルド用のアプリ名（`HycoHyco Debug`）・ウィジェット表示名を上書きする。
