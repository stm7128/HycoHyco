package com.github.stm7128.hycohyco.data.update

import com.hamondev.shevery.api.SheveryProvider

/**
 * 起動時 [onCreate] で親の `SheveryPrivilege.connectFast()` が自身へ再帰呼び出しするのを防ぐラッパー。
 * 接続は利用側（[ApkInstallCoordinator] / [PrivilegedApkInstaller]）で必要な時点に行う。
 */
class HycoSheveryProvider : SheveryProvider() {
    override fun onCreate(): Boolean = true
}
