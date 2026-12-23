package com.aether.player.core.dsa

/**
 * Thread-safe O(1) bounded LRU cache implemented with a custom Doubly-Linked List
 * and HashMap for zero-allocation-churn retrieval of parsed media metadata,
 * active-frame aspect ratios, and folder statistics.
 */
class MediaLruCache<K, V>(private val capacity: Int) {

    init {
        require(capacity > 0) { "LRU cache capacity must be > 0, got $capacity" }
    }

    private class Node<K, V>(
        val key: K,
        var value: V,
        var prev: Node<K, V>? = null,
        var next: Node<K, V>? = null,
    )

    private val map = HashMap<K, Node<K, V>>(capacity)
    private var head: Node<K, V>? = null // Most recently used
    private var tail: Node<K, V>? = null // Least recently used

    @Synchronized
    fun get(key: K): V? {
        val node = map[key] ?: return null
        moveToHead(node)
        return node.value
    }

    @Synchronized
    fun put(key: K, value: V): V? {
        val existing = map[key]
        if (existing != null) {
            val prevValue = existing.value
            existing.value = value
            moveToHead(existing)
            return prevValue
        }

        val newNode = Node(key = key, value = value)
        map[key] = newNode
        addToHead(newNode)

        if (map.size > capacity) {
            val evicted = removeTail()
            if (evicted != null) {
                map.remove(evicted.key)
            }
        }
        return null
    }

    @Synchronized
    fun remove(key: K): V? {
        val node = map.remove(key) ?: return null
        unlink(node)
        return node.value
    }

    @Synchronized
    fun containsKey(key: K): Boolean = map.containsKey(key)

    @Synchronized
    fun size(): Int = map.size

    @Synchronized
    fun clear() {
        map.clear()
        head = null
        tail = null
    }

    @Synchronized
    fun keysMostRecentFirst(): List<K> {
        val out = ArrayList<K>(map.size)
        var cur = head
        while (cur != null) {
            out.add(cur.key)
            cur = cur.next
        }
        return out
    }

    private fun moveToHead(node: Node<K, V>) {
        if (node === head) return
        unlink(node)
        addToHead(node)
    }

    private fun addToHead(node: Node<K, V>) {
        node.prev = null
        node.next = head
        head?.prev = node
        head = node
        if (tail == null) {
            tail = node
        }
    }

    private fun unlink(node: Node<K, V>) {
        val prev = node.prev
        val next = node.next
        if (prev != null) prev.next = next else head = next
        if (next != null) next.prev = prev else tail = prev
        node.prev = null
        node.next = null
    }

    private fun removeTail(): Node<K, V>? {
        val oldTail = tail ?: return null
        unlink(oldTail)
        return oldTail
    }
}
