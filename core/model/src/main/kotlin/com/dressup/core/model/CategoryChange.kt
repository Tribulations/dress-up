package com.dressup.core.model

/** Ways to get rid of categories that garments use. No garment is ever deleted or left without a category. */
sealed interface CategoryChange {
    /** The garments get [targetId] instead. Also how categories are merged. */
    data class MoveTo(val targetId: Long) : CategoryChange

    /** The garments just lose them; one that has no other gets [replacementId]. */
    data class Remove(val replacementId: Long? = null) : CategoryChange

    /**
     * The garments get the category's text from [values] (by category id) in [field] instead. One that already has
     * another value only changes with [overwrite], and one with no other category gets [replacementId].
     */
    data class TurnInto(
        val field: GarmentField,
        val values: Map<Long, String>,
        val replacementId: Long? = null,
        val overwrite: Boolean = false,
    ) : CategoryChange
}

/** What a [CategoryChange] does. Garments in [needCategory] and [conflicts] are left exactly as they are. */
data class CategoryPlan(
    val changed: List<Garment>,
    /** They would have no category left. */
    val needCategory: List<Garment>,
    /** They already have another value in the field. */
    val conflicts: List<Garment>,
)

/** Works out what [change] does to the [garments] that use any of the categories in [ids]. */
fun planCategoryChange(garments: List<Garment>, ids: Set<Long>, change: CategoryChange): CategoryPlan {
    val changed = mutableListOf<Garment>()
    val needCategory = mutableListOf<Garment>()
    val conflicts = mutableListOf<Garment>()
    garments.forEach { garment ->
        val leaving = garment.categoryIds.filter { it in ids }
        if (leaving.isEmpty()) return@forEach
        val categoryIds = remainingCategories(garment.categoryIds, ids, change)
        val details = newDetails(garment.details, leaving, change)
        when {
            details == null -> conflicts += garment
            categoryIds.isEmpty() -> needCategory += garment
            else -> changed += garment.copy(categoryIds = categoryIds, details = details)
        }
    }
    return CategoryPlan(changed, needCategory, conflicts)
}

private fun remainingCategories(current: List<Long>, ids: Set<Long>, change: CategoryChange): List<Long> = when (change) {
    is CategoryChange.MoveTo -> current.map { if (it in ids) change.targetId else it }.distinct()
    is CategoryChange.Remove -> (current - ids).ifEmpty { listOfNotNull(change.replacementId) }
    is CategoryChange.TurnInto -> (current - ids).ifEmpty { listOfNotNull(change.replacementId) }
}

/** Null when the garment already has another value, or would get several where only one fits. */
private fun newDetails(details: GarmentDetails, leaving: List<Long>, change: CategoryChange): GarmentDetails? {
    if (change !is CategoryChange.TurnInto) return details
    val values = leaving.mapNotNull { cleanValue(change.values[it]) }.distinctBy { it.lowercase() }
    if (values.size < leaving.distinctBy { cleanValue(change.values[it])?.lowercase() }.size) return null // nothing to turn it into
    if (change.field.single) {
        val existing = details.values(change.field).singleOrNull()
        val differs = existing != null && !existing.equals(values.first(), ignoreCase = true)
        if (values.size > 1 || (differs && !change.overwrite)) return null
    }
    return values.fold(details) { result, value -> result.plus(change.field, value) }
}

/** The text a category called [name] most likely stands for as a [field]: "Size 7" is the size "7". */
fun suggestedValue(name: String, field: GarmentField): String = if (field == GarmentField.SIZE) name.replace(SIZE_PREFIX, "") else name

/** The field the categories called [names] most likely belong in; a tag when there is no telling. */
fun suggestedField(names: List<String>): GarmentField = when {
    names.isEmpty() -> GarmentField.TAG
    names.all { SIZE_PREFIX.containsMatchIn(it) || SIZE.matches(it.trim()) } -> GarmentField.SIZE
    names.all { searchKey(it) in BOUGHT_WORDS } -> GarmentField.BOUGHT
    else -> GarmentField.TAG
}

private val SIZE_PREFIX = Regex("^(size|storlek|stl\\.?|str\\.?)\\s+", RegexOption.IGNORE_CASE)
private val SIZE = Regex("(x{0,3}[sl]|m|w?\\d+([.,]\\d+)?( ?[lx/] ?\\d+)?)", RegexOption.IGNORE_CASE)
private val BOUGHT_WORDS = setOf(
    "second hand", "secondhand", "second-hand", "vintage", "thrifted", "thrift", "flea market", "loppis", "online", "gift", "shop", "outlet",
)
