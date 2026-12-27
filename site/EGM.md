# site

## Overview
GitHub Pages で公開する HycoHyco 紹介サイトの静的ファイル群（`index.html`, `styles.css`, `app.js`, `robots.txt`, `sitemap.xml`）。クライアントサイドのスクリプトは `app.js` に集約され、OS 追従テーマ切替、ヒーロー内スクリーンショット切替、拡大ライトボックス、Obtainium 用 URL コピー、および最新リリース番号の軽量補完を担当する。

## Interface
- `[app.js:IIFE]` - `DOM` の要素 ID / 属性（`#themeToggle`, `[data-preview-btn]`, `#previewImg`, `#previewCap`, `#previewTrigger`, `#lightbox`, `#lightboxImg`, `#lightboxCaption`, `.lightbox-trigger`, `[data-lightbox-close]`, `#copyRepoBtn`, `#repoUrl`, `[data-latest-version]`）にイベントリスナーを接続する即時実行スクリプト。外部公開シンボルはなし。

## Invariants
- `[app.js:themeToggle]` - `localStorage` の `"hyco_site_theme"` が `"light"` または `"dark"` の場合のみ `document.documentElement.dataset.theme` を上書きし、未保存時は OS 設定（`prefers-color-scheme: dark`）を基準に動作する。
- `[app.js:lightbox]` - `Escape` キーおよび `[data-lightbox-close]` クリックでライトボックスを閉じ、`lastTrigger` にフォーカスを戻す。
- `[app.js:data-latest-version]` - GitHub Releases API 応答の `tag_name` が `/^v[0-9]+\.[0-9]+\.[0-9]+/` に一致する文字列のときのみ表示を更新し、取得失敗・不正応答時は静的テキストを維持する。

## Side Effects
- `[app.js:themeToggle]` - `document.documentElement.dataset.theme` の変更および `localStorage` キー `"hyco_site_theme"` への書き込み。
- `[app.js:lightbox]` - `document.body.style.overflow` の切替（`"hidden"` / `""`）とフォーカス移動。
- `[app.js:copyRepoBtn]` - `navigator.clipboard.writeText` によるリポジトリ URL コピーとボタン文言の一時変更（1,800 ms）。
- `[app.js:data-latest-version]` - `https://api.github.com/repos/stm7128/HycoHyco/releases/latest` への `fetch` 通信。

## Verification
- 静的ページのため自動単体テストなし（GitHub Pages 配信確認は `.github/workflows/pages.yml`）。
