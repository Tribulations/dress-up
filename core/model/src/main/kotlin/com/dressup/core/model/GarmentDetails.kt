package com.dressup.core.model

import kotlinx.serialization.Serializable

/** The optional facts about a garment that aren't what kind of garment it is (ARCHITECTURE.md §5). */
enum class GarmentField(val single: Boolean) {
    SIZE(single = true),
    BRAND(single = true),
    BOUGHT(single = true),
    TAG(single = false),
}

/**
 * A garment's size, brand, where it was bought ("Second hand"), and free tags ("Summer"). Plain text: the values to
 * pick from are simply the ones other garments have.
 */
@Serializable
data class GarmentDetails(
    val size: String? = null,
    val brand: String? = null,
    val bought: String? = null,
    val tags: List<String> = emptyList(),
) {
    fun values(field: GarmentField): List<String> = when (field) {
        GarmentField.SIZE -> listOfNotNull(size)
        GarmentField.BRAND -> listOfNotNull(brand)
        GarmentField.BOUGHT -> listOfNotNull(bought)
        GarmentField.TAG -> tags
    }

    /** Adds [value], replacing the one there when [field] has a single value. A blank or known value changes nothing. */
    fun plus(field: GarmentField, value: String): GarmentDetails {
        val clean = cleanValue(value) ?: return this
        return when (field) {
            GarmentField.SIZE -> copy(size = clean)
            GarmentField.BRAND -> copy(brand = clean)
            GarmentField.BOUGHT -> copy(bought = clean)
            GarmentField.TAG -> if (tags.any { it.equals(clean, ignoreCase = true) }) this else copy(tags = tags + clean)
        }
    }

    fun minus(field: GarmentField, value: String): GarmentDetails = when (field) {
        GarmentField.SIZE -> copy(size = size.takeIf { it != value })
        GarmentField.BRAND -> copy(brand = brand.takeIf { it != value })
        GarmentField.BOUGHT -> copy(bought = bought.takeIf { it != value })
        GarmentField.TAG -> copy(tags = tags - value)
    }

    fun toggle(field: GarmentField, value: String): GarmentDetails =
        if (value in values(field)) minus(field, value) else plus(field, value)

    /** Every value cleaned, as it is stored. */
    fun cleaned(): GarmentDetails = GarmentField.entries.fold(GarmentDetails()) { clean, field ->
        values(field).fold(clean) { details, value -> details.plus(field, value) }
    }
}

const val MAX_VALUE_LENGTH = 30

/** [text] on one line with single spaces, or null when nothing is left. */
fun cleanValue(text: String?): String? = cleanText(text?.replace(Regex("\\s+"), " "), MAX_VALUE_LENGTH)

/** Every value [field] has among [this], with how many garments have it; spellings that differ only in case are one. */
fun List<Garment>.valueCounts(field: GarmentField): Map<String, Int> =
    flatMap { it.details.values(field) }
        .groupBy { it.lowercase() }
        .map { (_, same) -> same.first() to same.size }
        .toMap()

private val LETTER_SIZES = listOf("xxs", "xs", "s", "m", "l", "xl", "xxl", "xxxl")
private val LEADING_NUMBER = Regex("^\\d+([.,]\\d+)?")

/** Sizes in wearing order: letter sizes small to large, then numbers by value, then the rest by name. */
val sizeOrder: Comparator<String> = compareBy<String>(
    { size -> LETTER_SIZES.indexOf(size.lowercase()).let { if (it < 0) LETTER_SIZES.size else it } },
    { size -> LEADING_NUMBER.find(size)?.value?.replace(',', '.')?.toDouble() ?: Double.MAX_VALUE },
    { size -> size.lowercase() },
)
