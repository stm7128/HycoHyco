package com.github.stm7128.hycohyco.ui.common

/**
 * 動画サマリー等のメモリキャッシュを最大保持件数付き（LRU）で管理するスレッドセーフなキャッシュ。
 */
class BoundedSummaryCache<V : Any>(
    private val maxEntries: Int = DEFAULT_MAX_ENTRIES
) {
    companion object {
        const val DEFAULT_MAX_ENTRIES = 500
    }

    init {
        require(maxEntries > 0) { "maxEntries must be positive: $maxEntries" }
    }

    private val lock = Any()
    private val map = object : LinkedHashMap<String, V>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, V>?): Boolean =
            size > maxEntries
    }

    val size: Int
        get() = synchronized(lock) { map.size }

    operator fun get(key: String): V? = synchronized(lock) { map[key] }

    fun containsKey(key: String): Boolean = synchronized(lock) { map.containsKey(key) }

    fun put(key: String, value: V) {
        synchronized(lock) { map[key] = value }
    }

    operator fun set(key: String, value: V) = put(key, value)

    fun invalidate(key: String): V? = synchronized(lock) { map.remove(key) }

    fun invalidateAll(keys: Iterable<String>) {
        synchronized(lock) { keys.forEach { map.remove(it) } }
    }

    fun clear() {
        synchronized(lock) { map.clear() }
    }

    fun snapshotKeys(): List<String> = synchronized(lock) { map.keys.toList() }
}
