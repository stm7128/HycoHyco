package com.github.stm7128.hycohyco.player.service

import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.github.stm7128.hycohyco.player.QueueSkipAvailability

/**
 * Android `SparseBooleanArray` に依存しない純粋 Kotlin 版のコマンド合成関数。
 * JVM 単体テストから直接境界検証するために切り出している。
 */
internal fun mergeQueueCommandCodes(
    baseCommands: Set<Int>,
    availability: QueueSkipAvailability,
    isTransitioning: Boolean = false,
): Set<Int> {
    val result = LinkedHashSet(baseCommands)
    if (availability.isQueueActive) {
        if (availability.canSkipPrevious) {
            result.add(Player.COMMAND_SEEK_TO_PREVIOUS)
            result.add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
        } else {
            result.remove(Player.COMMAND_SEEK_TO_PREVIOUS)
            result.remove(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
        }
        if (availability.canSkipNext) {
            result.add(Player.COMMAND_SEEK_TO_NEXT)
            result.add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
        } else {
            result.remove(Player.COMMAND_SEEK_TO_NEXT)
            result.remove(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
        }
    }
    if (isTransitioning) {
        result.remove(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)
        result.remove(Player.COMMAND_SEEK_BACK)
        result.remove(Player.COMMAND_SEEK_FORWARD)
        result.remove(Player.COMMAND_SEEK_TO_DEFAULT_POSITION)
    }
    return result
}

/**
 * キュー有効状態と切替中フラグに応じて、OS / MediaSession へ公開する利用可能コマンドを合成する。
 */
@OptIn(UnstableApi::class)
internal fun mergeQueueCommands(
    base: Player.Commands,
    availability: QueueSkipAvailability,
    isTransitioning: Boolean = false,
): Player.Commands {
    val baseCodes = LinkedHashSet<Int>(base.size())
    for (i in 0 until base.size()) {
        baseCodes.add(base.get(i))
    }
    val mergedCodes = mergeQueueCommandCodes(baseCodes, availability, isTransitioning)
    val builder = Player.Commands.Builder()
    mergedCodes.forEach { builder.add(it) }
    return builder.build()
}

/**
 * 複数リスナーごとに前回通知済みコマンド集合を管理し、差分通知漏れと自己解除時の例外を防ぐレジストリ。
 */
internal class SessionListenerRegistry<L : Any, P : Any>(
    private val onDetachProxy: (P) -> Unit,
) {
    private class Entry<L : Any, P : Any>(
        val listener: L,
        val proxy: P,
        var lastEmittedCommands: Set<Int>? = null,
    )

    private val entries = java.util.IdentityHashMap<L, Entry<L, P>>()

    fun contains(listener: L): Boolean = entries.containsKey(listener)

    fun register(listener: L, proxy: P): Boolean {
        if (entries.containsKey(listener)) return false
        entries[listener] = Entry(listener = listener, proxy = proxy)
        return true
    }

    fun unregister(listener: L): P? = entries.remove(listener)?.proxy

    /** 指定リスナーへ差分がある場合のみ通知する。 */
    fun notifyIfChanged(listener: L, commands: Set<Int>, emit: (L) -> Unit): Boolean {
        val entry = entries[listener] ?: return false
        if (entry.lastEmittedCommands == commands) return false
        entry.lastEmittedCommands = commands
        emit(listener)
        return true
    }

    /** 全登録リスナーをスナップショット走査し、個別に差分通知する。 */
    fun notifyAllIfChanged(commands: Set<Int>, emit: (L) -> Unit) {
        val snapshot = entries.values.toList()
        for (entry in snapshot) {
            if (!entries.containsKey(entry.listener)) continue
            if (entry.lastEmittedCommands != commands) {
                entry.lastEmittedCommands = commands
                emit(entry.listener)
            }
        }
    }

    /** 全プロキシを解除して内部マップを空にする。 */
    fun disposeAll() {
        val snapshot = entries.values.toList()
        entries.clear()
        for (entry in snapshot) {
            onDetachProxy(entry.proxy)
        }
    }
}
