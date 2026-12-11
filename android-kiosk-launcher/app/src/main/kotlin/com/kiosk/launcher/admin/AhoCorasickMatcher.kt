package com.kiosk.launcher.admin

/**
 * Deterministic multi-pattern Aho-Corasick matcher for O(n) case-insensitive
 * keyword and domain detection on volatile address-bar / window strings.
 *
 * Pure Kotlin (zero Android framework dependencies) so it stays fast and unit-testable.
 */
class AhoCorasickMatcher private constructor(
    private val nodes: List<Node>
) {

    private class Node {
        val next = HashMap<Char, Int>(4)
        var fail = 0
        var matchedPattern: String? = null
    }

    val isEmpty: Boolean
        get() = nodes.size <= 1 && nodes[0].next.isEmpty()

    fun containsAny(text: CharSequence?): Boolean = findFirstMatch(text) != null

    fun findFirstMatch(text: CharSequence?): String? {
        if (text.isNullOrEmpty() || isEmpty) return null
        var state = 0
        for (i in 0 until text.length) {
            val ch = text[i].lowercaseChar()
            while (state != 0 && !nodes[state].next.containsKey(ch)) {
                state = nodes[state].fail
            }
            state = nodes[state].next[ch] ?: 0
            val hit = nodes[state].matchedPattern
            if (hit != null) return hit
        }
        return null
    }

    companion object {
        fun compile(patterns: Collection<String>): AhoCorasickMatcher {
            val root = Node()
            val nodes = mutableListOf(root)

            val cleaned = patterns
                .asSequence()
                .map { it.trim().lowercase() }
                .filter { it.length >= 2 }
                .distinct()
                .toList()

            for (pattern in cleaned) {
                var curr = 0
                for (ch in pattern) {
                    val existing = nodes[curr].next[ch]
                    if (existing != null) {
                        curr = existing
                    } else {
                        val nextIdx = nodes.size
                        nodes.add(Node())
                        nodes[curr].next[ch] = nextIdx
                        curr = nextIdx
                    }
                }
                if (nodes[curr].matchedPattern == null) {
                    nodes[curr].matchedPattern = pattern
                }
            }

            val queue = ArrayDeque<Int>()
            for (childIdx in root.next.values) {
                nodes[childIdx].fail = 0
                queue.addLast(childIdx)
            }

            while (queue.isNotEmpty()) {
                val r = queue.removeFirst()
                for ((ch, targetIdx) in nodes[r].next) {
                    queue.addLast(targetIdx)
                    var fallback = nodes[r].fail
                    while (fallback != 0 && !nodes[fallback].next.containsKey(ch)) {
                        fallback = nodes[fallback].fail
                    }
                    val failTarget = nodes[fallback].next[ch] ?: 0
                    nodes[targetIdx].fail = failTarget
                    if (nodes[targetIdx].matchedPattern == null) {
                        nodes[targetIdx].matchedPattern = nodes[failTarget].matchedPattern
                    }
                }
            }

            return AhoCorasickMatcher(nodes)
        }
    }
}
