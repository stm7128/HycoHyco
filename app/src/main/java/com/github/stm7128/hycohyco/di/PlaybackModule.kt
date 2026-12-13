package com.github.stm7128.hycohyco.di

import com.github.stm7128.hycohyco.player.PlaybackQueueBridge
import org.koin.dsl.module

/**
 * 再生キュー・MediaSession 連携用 Koin DI モジュール
 */
val playbackModule = module {
    single { PlaybackQueueBridge() }
}
