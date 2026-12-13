package com.github.stm7128.hycohyco.ui.common

import androidx.compose.runtime.staticCompositionLocalOf

/**
 * 画面階層を問わずルート上のログインシートを起動するための CompositionLocal。
 */
val LocalLoginLauncher = staticCompositionLocalOf<(() -> Unit)?> { null }
