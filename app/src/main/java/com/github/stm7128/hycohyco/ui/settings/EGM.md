# ui/settings

## Overview
Settings feature UI managing Niconico account authentication (WebView login and cookie import), dual-theme and dark/AMOLED preferences, general player/home/sharing behavior, danmaku display settings, comment NG filters, default network video quality, JSON backup/restore, and app info.

## Interface
- `[SettingsScreen.kt:SettingsScreen]` - Top-level scrollable settings screen wiring `AuthRepository`, `PlayerPreferencesDataSource`, `NgPreferencesDataSource`, `LoginSheet`, `UserDetailSheet`, and `QualitySelectorSheet`.
- `[NicoAccountCard.kt:NicoAccountCard]` - Account status card showing guest login CTA or user profile/PREMIUM badge and logout action.
- `[LoginSheet.kt:LoginSheet]` - `ModalBottomSheet` supporting Niconico WebView login (`NicoWebLoginView`) and direct `user_session` cookie paste.
- `[NicoWebLoginView.kt:NicoWebLoginView]` - `AndroidView` WebView wrapper that extracts `user_session` cookies automatically or on manual trigger.
- `[QualitySelectorSheet.kt:QualitySelectorSheet]` - `ModalBottomSheet` selecting `QualityPreference` for Wi-Fi or cellular playback.
- `[SettingsThemeSection.kt:SettingsThemeSection]` - Appearance section for `AppThemeMode`, Dynamic Color, `DarkThemeConfig`, and AMOLED pure black.
- `[SettingsGeneralSection.kt:SettingsGeneralSection]` - Home startup tab, Shorts bottom tab visibility, `PlayerGestureMode`, double-tap seek seconds, autoplay, resume, auto-PiP, audio coexistence, and `nicovideo.gay` share toggle.
- `[SettingsDanmakuSection.kt:SettingsDanmakuSection]` - Danmaku enablement, opacity slider, font scale, speed scale, and `DanmakuAreaMode` controls.
- `[SettingsNgFilterSection.kt:SettingsNgFilterSection]` - Comment NG filter controls for 184 hiding, NG score threshold, NG words, and NG user IDs.
- `[SettingsBackupSection.kt:SettingsBackupSection]` - JSON export/import backup section using Android SAF launchers and `BackupManager`.
- `[SettingsAppInfoSection.kt:SettingsAppInfoSection]` - Read-only card displaying app name, `PackageManager` version name, and active design system.

## Invariants
- `[NicoWebLoginView.kt:NicoWebLoginView]` restricts WebView usage strictly to Niconico authentication (`https://account.nicovideo.jp/login?site=niconico`); upon extracting a valid `user_session` (neither blank nor `"deleted"`), it sets `hasExtracted = true`, destroys the `WebView`, and clears all cookies immediately (also enforced on `DisposableEffect` dispose).
- `[SettingsThemeSection.kt:SettingsThemeSection]` displays the Dynamic Color toggle only when `themeSettings.themeMode == AppThemeMode.MATERIAL_YOU` and disables the AMOLED black switch when `themeSettings.darkThemeConfig == DarkThemeConfig.LIGHT`.
- `[SettingsNgFilterSection.kt:SettingsNgFilterSection]` trims and deduplicates NG words and NG user IDs before saving `CommentNgConfig`.
- `[SettingsDanmakuSection.kt:SettingsDanmakuSection]` stages opacity slider changes in `alphaDraft` and commits `DanmakuDisplaySettings` in `onValueChangeFinished`.

## Side Effects
- `[SettingsScreen.kt:SettingsScreen]` writes preferences asynchronously to `PlayerPreferencesDataSource` and `NgPreferencesDataSource`, and invokes `AuthRepository.logout()`.
- `[LoginSheet.kt:LoginSheet]` calls `AuthRepository.importSessionCookie` to verify and persist session credentials.
- `[NicoWebLoginView.kt:NicoWebLoginView]` loads remote authentication pages in `WebView` and mutates `android.webkit.CookieManager` (enables cookies during login and invokes `removeAllCookies(null)` on extraction/dispose).
- `[SettingsBackupSection.kt:SettingsBackupSection]` launches system SAF document pickers, reads/writes JSON files via `BackupManager.exportBackup` / `BackupManager.importBackup`, and displays `Toast` messages.
- `[SettingsAppInfoSection.kt:SettingsAppInfoSection]` queries Android `PackageManager.getPackageInfo`.

## Verification
- Run: `./gradlew :app:assembleDebug`
