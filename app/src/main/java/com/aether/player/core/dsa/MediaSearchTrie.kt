package com.aether.player.core.dsa

/**
 * Case-insensitive Prefix Trie providing O(L) prefix lookup and multi-token
 * intersection search across thousands of media titles, filenames, and folders
 * with zero regex backtracking or main-thread lag.
 *
 * Thread safety: build immutable snapshots on `Dispatchers.Default` and swap references.
 */
class MediaSearchTrie<T>(
    private val idSelector: (T) -> String,
    private val textSelector: (T) -> String,
) {
    private class TrieNode {
        val children = HashMap<Char, TrieNode>(4)
        val itemIndices = ArrayList<Int>(4)
    }

    private val root = TrieNode()
    private val items = ArrayList<T>()

    val size: Int get() = items.size

    fun build(source: List<T>): MediaSearchTrie<T> {
        items.clear()
        root.children.clear()
        root.itemIndices.clear()
        items.addAll(source)

        for (index in items.indices) {
            val tokens = tokenize(textSelector(items[index]))
            val seen = HashSet<String>(tokens.size)
            for (token in tokens) {
                if (seen.add(token)) {
                    insertToken(token, index)
                }
            }
        }
        return this
    }

    private fun insertToken(token: String, itemIndex: Int) {
        var node = root
        for (ch in token) {
            val next = node.children.getOrPut(ch) { TrieNode() }
            next.itemIndices.add(itemIndex)
            node = next
        }
    }

    /**
     * Searches all items matching every whitespace-separated query token as a prefix.
     * Complexity: O(sum(tokenLength) + resultIntersection).
     */
    fun search(query: String, limit: Int = Int.MAX_VALUE): List<T> {
        val tokens = tokenize(query)
        if (tokens.isEmpty()) {
            return if (limit >= items.size) items.toList() else items.subList(0, limit.coerceAtLeast(0)).toList()
        }

        // Start with the smallest posting list for fast intersection
        var candidateSet: MutableSet<Int>? = null
        val sortedTokens = tokens.sortedByDescending { it.length }

        for (token in sortedTokens) {
            val posting = lookupIndices(token)
            if (posting.isEmpty()) return emptyList()
            if (candidateSet == null) {
                candidateSet = HashSet(posting)
            } else {
                candidateSet.retainAll(posting.toSet())
                if (candidateSet.isEmpty()) return emptyList()
            }
        }

        val indices = candidateSet ?: return emptyList()
        val result = ArrayList<T>(minOf(indices.size, limit.coerceAtLeast(0)))
        val seenIds = HashSet<String>(indices.size)
        for (idx in indices.sorted()) {
            val item = items[idx]
            if (seenIds.add(idSelector(item))) {
                result.add(item)
                if (result.size >= limit) break
            }
        }
        return result
    }

    private fun lookupIndices(prefix: String): List<Int> {
        var node = root
        for (ch in prefix) {
            node = node.children[ch] ?: return emptyList()
        }
        return node.itemIndices
    }

    companion object {
        fun tokenize(raw: String): List<String> {
            val tokens = ArrayList<String>(8)
            val sb = StringBuilder()
            for (ch in raw) {
                if (ch.isLetterOrDigit()) {
                    sb.append(ch.lowercaseChar())
                } else if (sb.isNotEmpty()) {
                    tokens.add(sb.toString())
                    sb.clear()
                }
            }
            if (sb.isNotEmpty()) tokens.add(sb.toString())
            return tokens
        }
    }
}
