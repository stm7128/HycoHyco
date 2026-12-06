# app

## Overview
Android アプリケーション Gradle モジュール（`com.github.stm7128.hycohyco`）。ビルド種別（Debug ビルド用 `.debug` サフィックス含む）・R8 最適化・署名設定・ProGuard ルール・依存ライブラリおよび `src/` 配下のソースセットを管理する。

## Subdirectories & Boundaries
- `src`: [./src/EGM.md](./src/EGM.md) — `main`（Manifest・リソース・Kotlin 本体ソース）・`debug`（Debug 専用リソース）・`test`（JVM 単体テスト）ソースセットを格納する。

## Verification
- 実行: `./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleRelease`
