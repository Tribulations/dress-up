package com.dressup.core.model

import java.text.Normalizer

/** [text] for comparing: lower case, without accents, with single spaces. */
fun searchKey(text: String): String =
    Normalizer.normalize(text.trim().lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").replace(Regex("\\s+"), " ")

/**
 * The [items] that match [query], the best first: the same text, starting with it, a word starting with it, containing
 * it, and last the ones that are one or two letters off ("sweter" finds Sweater). A blank query matches everything.
 */
fun <T> searchByText(items: List<T>, query: String, text: (T) -> String): List<T> {
    val wanted = searchKey(query)
    if (wanted.isEmpty()) return items
    return items.mapNotNull { item -> matchRank(searchKey(text(item)), wanted)?.let { it to item } }
        .sortedBy { it.first }
        .map { it.second }
}

private fun matchRank(text: String, wanted: String): Int? = when {
    text == wanted -> 0
    text.startsWith(wanted) -> 1
    text.split(' ', '-').any { it.startsWith(wanted) } -> 2
    wanted in text -> 3
    isNear(text, wanted) || isNear(text.take(wanted.length), wanted) -> 4 // the second: while still typing
    else -> null
}

private fun isNear(a: String, b: String): Boolean {
    val allowed = if (minOf(a.length, b.length) >= 6) 2 else 1
    // Short texts (sizes, "Hat"/"Bag") differ by one letter all the time, so only longer ones count as typos.
    return minOf(a.length, b.length) >= 4 && a.none { it.isDigit() } && editDistance(a, b) <= allowed
}

/** How many letters to add, remove or change to get from [a] to [b]. */
private fun editDistance(a: String, b: String): Int {
    var row = IntArray(b.length + 1) { it }
    a.forEachIndexed { i, char ->
        val next = IntArray(b.length + 1)
        next[0] = i + 1
        b.forEachIndexed { j, other ->
            next[j + 1] = minOf(row[j + 1] + 1, next[j] + 1, row[j] + if (char == other) 0 else 1)
        }
        row = next
    }
    return row[b.length]
}

/** Whether [name] mentions [phrase] as whole words, also in the plural or singular ("Levi's jeans" mentions Jeans). */
fun mentions(name: String, phrase: String): Boolean {
    val words = words(name)
    val wanted = words(phrase)
    return wanted.isNotEmpty() && words.windowed(wanted.size).any { it == wanted }
}

private fun words(text: String): List<String> =
    searchKey(text).split(Regex("[^\\p{L}\\p{N}']+")).filter { it.isNotEmpty() }.map { if (it.length > 3) it.removeSuffix("s") else it }
