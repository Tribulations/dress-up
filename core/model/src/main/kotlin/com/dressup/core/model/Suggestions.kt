package com.dressup.core.model

/** What the garment editor has so far, to base suggestions on. */
data class SuggestionContext(
    val name: String,
    val categoryIds: List<Long>,
    val details: GarmentDetails,
    /** The other garments, the newest first. */
    val others: List<Garment>,
)

/**
 * Suggestions come only from the user's own wardrobe, on the device, and are only ever offered (ARCHITECTURE.md §7.1).
 * Categories the name mentions come first. Then, with something picked: the ones picked together with it before; with
 * nothing picked: the ones used most, where the latest garments count extra.
 */
fun suggestCategories(context: SuggestionContext, categories: List<Category>, limit: Int = 5): List<Category> {
    val picked = context.categoryIds.toSet()
    val scores = HashMap<Long, Int>()
    context.others.forEachIndexed { index, garment ->
        val shared = garment.categoryIds.count { it in picked }
        val score = if (picked.isEmpty()) weight(index) else shared
        if (score > 0) garment.categoryIds.forEach { scores.merge(it, score, Int::plus) }
    }
    val candidates = categories.filter { !it.hidden && it.id !in picked }
    val ranked = candidates.sortedByDescending { (if (mentions(context.name, it.name)) NAMED else 0) + (scores[it.id] ?: 0) }
    // An empty wardrobe has nothing to go on yet: the first categories are better than none.
    if (picked.isEmpty()) return ranked.take(limit)
    return ranked.filter { it.id in scores || mentions(context.name, it.name) }.take(limit)
}

/**
 * Values for [field]: those the name mentions, then those of garments with the same main category. Except for sizes,
 * which only mean something within a category, also those of the latest garments. Nothing once a single value is set.
 */
fun suggestValues(context: SuggestionContext, field: GarmentField, limit: Int = 4): List<String> {
    val taken = context.details.values(field)
    if (field.single && taken.isNotEmpty()) return emptyList()
    val main = context.categoryIds.firstOrNull()
    val scores = HashMap<String, Int>()
    context.others.forEachIndexed { index, garment ->
        val sameKind = main != null && main in garment.categoryIds
        garment.details.values(field).forEach { value ->
            val recent = if (field != GarmentField.SIZE && index < RECENT) 1 else 0
            val named = if (field != GarmentField.SIZE && mentions(context.name, value)) NAMED else 0
            scores.merge(value, recent + named + if (sameKind) SAME_KIND else 0, Int::plus)
        }
    }
    return scores.filter { (value, score) -> score > 0 && taken.none { it.equals(value, ignoreCase = true) } }
        .toList()
        .sortedWith(compareByDescending<Pair<String, Int>> { it.second }.thenBy { it.first.lowercase() })
        .map { it.first }
        .distinctBy { it.lowercase() }
        .take(limit)
}

private fun weight(index: Int) = if (index < RECENT) SAME_KIND else 1

private const val NAMED = 100_000
private const val SAME_KIND = 3
private const val RECENT = 5
