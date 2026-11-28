package com.alpharays.mobiledebugconsole.internal

/** Not thread-safe; callers guard access. */
internal class RingBuffer<T : Any>(val capacity: Int) {
    init {
        require(capacity > 0) { "capacity must be > 0" }
    }

    private val items = arrayOfNulls<Any>(capacity)
    private var head = 0
    var size: Int = 0
        private set

    /** Returns the evicted item, if any. */
    @Suppress("UNCHECKED_CAST")
    fun add(item: T): T? {
        val slot = (head + size) % capacity
        val evicted = if (size == capacity) items[slot] as T else null
        items[slot] = item
        if (size < capacity) size++ else head = (head + 1) % capacity
        return evicted
    }

    /** Replaces the newest item matching [predicate]; returns the replacement or null if none matched. */
    @Suppress("UNCHECKED_CAST")
    fun replaceLast(predicate: (T) -> Boolean, transform: (T) -> T): T? {
        for (i in size - 1 downTo 0) {
            val slot = (head + i) % capacity
            val item = items[slot] as T
            if (predicate(item)) return transform(item).also { items[slot] = it }
        }
        return null
    }

    @Suppress("UNCHECKED_CAST")
    fun toList(): List<T> = List(size) { items[(head + it) % capacity] as T }

    fun clear() {
        items.fill(null)
        head = 0
        size = 0
    }
}
