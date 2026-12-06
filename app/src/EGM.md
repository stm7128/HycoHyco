# src

## Overview
Android モジュール `:app` のソースセットコンテナ（`main`・`debug`・`test`）。

## Subdirectories & Boundaries
- `main`: [./main/EGM.md](./main/EGM.md) — アプリ本体の `AndroidManifest.xml`、リソース、および全 Kotlin ソースパッケージ。
- `debug`: [./debug/EGM.md](./debug/EGM.md) — Debug ビルド専用リソース（`HycoHyco Debug` 表示名など）。
- `test`: JVM 上で動作する単体テスト群（DTO マッピング、URL・コマンド解析、弾幕レイアウト、自由高さシート計算、ユーザー詳細操作・ページング、`HycoColorScheme` 検証）。
