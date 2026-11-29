package com.dressup.feature.wardrobe

import com.dressup.core.model.Category
import com.dressup.core.model.Garment
import com.dressup.core.model.GarmentColour
import com.dressup.core.model.GarmentField
import com.dressup.core.model.WearSummary
import com.dressup.core.model.sizeOrder

/** What the wardrobe grid shows. Empty sets mean "no filter". */
data class WardrobeFilter(
    val categoryIds: Set<Long> = emptySet(),
    val colours: Set<GarmentColour> = emptySet(),
    val likedOnly: Boolean = false,
    val values: Map<GarmentField, Set<String>> = emptyMap(),
    val sort: WardrobeSort = WardrobeSort.NEWEST,
) {
    val isActive: Boolean get() = categoryIds.isNotEmpty() || colours.isNotEmpty() || likedOnly || values.values.any { it.isNotEmpty() }

    /** What is picked in [kind], as the keys of its choices. */
    fun selected(kind: FilterKind): Set<String> = when (kind) {
        FilterKind.CATEGORY -> categoryIds.map { it.toString() }.toSet()
        FilterKind.COLOUR -> colours.map { it.key }.toSet()
        else -> kind.field?.let(values::get).orEmpty()
    }

    fun select(kind: FilterKind, keys: Set<String>): WardrobeFilter = when (kind) {
        FilterKind.CATEGORY -> copy(categoryIds = keys.mapNotNull { it.toLongOrNull() }.toSet())
        FilterKind.COLOUR -> copy(colours = keys.mapNotNull(GarmentColour::fromKeyOrNull).toSet())
        else -> kind.field?.let { copy(values = values + (it to keys)) } ?: this
    }

    fun matches(garment: Garment): Boolean =
        (!likedOnly || garment.ratings.liked) &&
            FilterKind.entries.all { kind ->
                val wanted = selected(kind)
                wanted.isEmpty() || kind.keysOf(garment).any { key -> wanted.any { it.equals(key, ignoreCase = true) } }
            }
}

/** What the wardrobe can be filtered by; each has its own chip and sheet. */
enum class FilterKind(val field: GarmentField? = null) {
    CATEGORY,
    COLOUR,
    SIZE(GarmentField.SIZE),
    BRAND(GarmentField.BRAND),
    BOUGHT(GarmentField.BOUGHT),
    TAG(GarmentField.TAG),
    ;

    fun keysOf(garment: Garment): List<String> = when (this) {
        CATEGORY -> garment.categoryIds.map { it.toString() }
        COLOUR -> garment.colours.map { it.key }
        else -> field?.let(garment.details::values).orEmpty()
    }
}

/** One thing to filter by. [count]: how many garments it gives together with the other kinds' filters. */
data class FilterChoice(val key: String, val label: String, val count: Int, val colour: GarmentColour? = null)

/**
 * The choices of every kind some garment has. A choice that gives nothing together with the other filters is left out,
 * unless it is picked, so no tap leads to an empty grid.
 */
internal fun filterChoices(garments: List<Garment>, categories: List<Category>, filter: WardrobeFilter): Map<FilterKind, List<FilterChoice>> =
    FilterKind.entries.associateWith { kind ->
        val candidates = garments.filter(filter.select(kind, emptySet())::matches)
        val counts = candidates.flatMap { garment -> kind.keysOf(garment).map { it.lowercase() } }.groupingBy { it }.eachCount()
        kind.allChoices(garments, categories)
            .map { it.copy(count = counts[it.key.lowercase()] ?: 0) }
            .filter { it.count > 0 || it.key in filter.selected(kind) }
    }.filterValues { it.isNotEmpty() }

private fun FilterKind.allChoices(garments: List<Garment>, categories: List<Category>): List<FilterChoice> {
    val used = garments.flatMap { keysOf(it) }.distinctBy { it.lowercase() }
    return when (this) {
        FilterKind.CATEGORY -> categories.filter { it.id.toString() in used }.sortedBy { it.name.lowercase() }
            .map { FilterChoice(it.id.toString(), it.name, 0) }
        FilterKind.COLOUR -> GarmentColour.entries.filter { it.key in used }.map { FilterChoice(it.key, "", 0, it) }
        FilterKind.SIZE -> used.sortedWith(sizeOrder).map { FilterChoice(it, it, 0) }
        else -> used.sortedBy { it.lowercase() }.map { FilterChoice(it, it, 0) }
    }
}

/** Drops picks no garment has any more (a deleted category, a tag just removed), which would hide everything. */
internal fun WardrobeFilter.onlyExisting(garments: List<Garment>): WardrobeFilter =
    FilterKind.entries.fold(this) { filter, kind ->
        val picked = filter.selected(kind)
        if (picked.isEmpty()) return@fold filter
        val used = garments.flatMap { kind.keysOf(it) }.map { it.lowercase() }.toSet()
        filter.select(kind, picked.filter { it.lowercase() in used }.toSet())
    }

enum class WardrobeSort { NEWEST, OLDEST, RATING, CATEGORY, MOST_WORN, LEAST_WORN }

/**
 * Filters and sorts [garments]. A garment matches a category filter through any of its categories; [WardrobeSort.CATEGORY]
 * sorts by the main one, in the order of [categories]. The wear sorts use [wears] (from the diary; a garment missing
 * from it was never worn): most worn first, or least worn (never worn) first; on equal counts the one worn most
 * recently comes first, then the newest.
 */
internal fun applyFilter(
    garments: List<Garment>,
    categories: List<Category>,
    filter: WardrobeFilter,
    wears: Map<Long, WearSummary> = emptyMap(),
): List<Garment> {
    val shown = garments.filter(filter::matches)
    val newestFirst = compareByDescending<Garment> { it.createdAtMillis }.thenByDescending { it.id }
    val comparator = when (filter.sort) {
        WardrobeSort.NEWEST -> newestFirst
        WardrobeSort.OLDEST -> compareBy<Garment> { it.createdAtMillis }.thenBy { it.id }
        // Unrated garments last.
        WardrobeSort.RATING -> compareByDescending<Garment> { it.ratings.overall?.halfStars ?: 0 }.then(newestFirst)
        WardrobeSort.CATEGORY -> {
            val position = categories.withIndex().associate { (index, category) -> category.id to index }
            compareBy<Garment> { position[it.categoryIds.firstOrNull()] ?: Int.MAX_VALUE }.then(newestFirst)
        }
        WardrobeSort.MOST_WORN, WardrobeSort.LEAST_WORN -> {
            val count = compareBy<Garment> { (wears[it.id] ?: WearSummary.NEVER).count }
            val lastWorn = compareByDescending<Garment> { wears[it.id]?.lastWorn?.toEpochDay() ?: Long.MIN_VALUE }
            (if (filter.sort == WardrobeSort.MOST_WORN) count.reversed() else count).then(lastWorn).then(newestFirst)
        }
    }
    return shown.sortedWith(comparator)
}
