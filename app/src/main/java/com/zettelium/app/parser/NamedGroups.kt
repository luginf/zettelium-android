package com.zettelium.app.parser

import java.util.concurrent.ConcurrentHashMap

/**
 * Groupes nommés sans `Matcher.start(String)` (API 26, absent d'Android 7.1) : l'index du
 * groupe est déduit du motif lui-même.
 */
private val namedIndexCache = ConcurrentHashMap<String, Map<String, Int>>()

private fun namedIndexes(pattern: String): Map<String, Int> = namedIndexCache.getOrPut(pattern) {
    val map = HashMap<String, Int>()
    var count = 0
    var i = 0
    var inClass = false
    while (i < pattern.length) {
        val c = pattern[i]
        when {
            c == '\\' -> i++
            inClass -> if (c == ']') inClass = false
            c == '[' -> inClass = true
            c == '(' -> {
                if (i + 1 < pattern.length && pattern[i + 1] == '?') {
                    if (i + 2 < pattern.length && pattern[i + 2] == '<' && i + 3 < pattern.length &&
                        pattern[i + 3] != '=' && pattern[i + 3] != '!') {
                        count++
                        val close = pattern.indexOf('>', i)
                        map[pattern.substring(i + 3, close)] = count
                    }
                } else {
                    count++
                }
            }
        }
        i++
    }
    map
}

fun MatchResult.namedGroup(regex: Regex, name: String): String? {
    val index = namedIndexes(regex.pattern)[name] ?: return null
    return groups[index]?.value
}
