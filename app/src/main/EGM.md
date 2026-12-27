# main

## Overview
Primary Android source set containing application manifest, resources, and Kotlin source code under `java/`.

## Subdirectories & Boundaries
- `java`: [./java/EGM.md](./java/EGM.md) — Kotlin source root (`com.github.stm7128.hycohyco`).
- `aidl/` (AIDL definition directory; no contract file) — Shizuku / Shevery privileged APK installer interface (`com/github/stm7128/hycohyco/data/update/IApkInstallUserService.aidl`).
- `res/` (resource directory; no contract file) — Android resources across `drawable/`, `layout/` (`view_texture_player.xml`), `mipmap-anydpi-v26/`, `values/` (`strings.xml`), and `xml/` (backup/data-extraction rules and `hyco_player_widget_info.xml`).
