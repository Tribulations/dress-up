package com.dressup.feature.wardrobe

import com.dressup.core.model.Category
import com.dressup.core.model.Garment
import com.dressup.core.model.GarmentColour
import com.dressup.core.model.GarmentDetails
import com.dressup.core.model.Rating
import com.dressup.core.model.Ratings
import org.junit.Assert.assertEquals
import org.junit.Test
import com.dressup.core.model.WearSummary
import java.time.LocalDate

class WardrobeFilterTest {
    private val pants = Category(id = 1, name = "Pants", builtIn = true, hidden = false)
    private val shirt = Category(id = 2, name = "Shirt", builtIn = true, hidden = false)
    private val categories = listOf(pants, shirt)

    private val sportswear = Category(id = 3, name = "Sportswear", builtIn = false, hidden = false)

    private fun garment(
        id: Long,
        category: Category,
        colour: GarmentColour? = null,
        moreColours: List<GarmentColour> = emptyList(),
        rating: Int? = null,
        liked: Boolean = false,
        also: List<Category> = emptyList(),
    ) = Garment(
        id = id,
        name = null,
        description = null,
        categoryIds = (listOf(category) + also).map { it.id },
        colours = listOfNotNull(colour) + moreColours,
        photoFileName = null,
        cutoutFileName = null,
        ratings = Ratings(overall = Rating.fromHalfStarsOrNull(rating), liked = liked),
        createdAtMillis = id * 1000,
    )

    private val blueShirt = garment(1, shirt, GarmentColour.BLUE, rating = 6)
    private val blackPants = garment(2, pants, GarmentColour.BLACK, liked = true)
    private val bluePants = garment(3, pants, GarmentColour.BLUE, rating = 9, liked = true, also = listOf(sportswear))
    private val all = listOf(blueShirt, blackPants, bluePants)

    private fun ids(filter: WardrobeFilter) = applyFilter(all, categories, filter).map { it.id }

    @Test
    fun `no filter shows everything, newest first`() {
        assertEquals(listOf(3L, 2L, 1L), ids(WardrobeFilter()))
    }

    @Test
    fun `filters combine`() {
        val filter = WardrobeFilter(categoryIds = setOf(pants.id), colours = setOf(GarmentColour.BLUE))
        assertEquals(listOf(3L), ids(filter))
    }

    @Test
    fun `several values of one filter mean any of them`() {
        assertEquals(listOf(3L, 2L, 1L), ids(WardrobeFilter(colours = setOf(GarmentColour.BLUE, GarmentColour.BLACK))))
    }

    @Test
    fun `a garment with several colours shows up under each of them`() {
        val stripes = garment(4, shirt, GarmentColour.WHITE, moreColours = listOf(GarmentColour.NAVY, GarmentColour.MULTI))
        fun ids(filter: WardrobeFilter) = applyFilter(all + stripes, categories, filter).map { it.id }
        assertEquals(listOf(4L), ids(WardrobeFilter(colours = setOf(GarmentColour.WHITE))))
        assertEquals(listOf(4L), ids(WardrobeFilter(colours = setOf(GarmentColour.NAVY))))
        assertEquals(listOf(4L), ids(WardrobeFilter(colours = setOf(GarmentColour.MULTI))))
        assertEquals(listOf(4L, 3L, 1L), ids(WardrobeFilter(colours = setOf(GarmentColour.NAVY, GarmentColour.BLUE))))
    }

    @Test
    fun `a garment matches a category filter through any of its categories`() {
        assertEquals(listOf(3L), ids(WardrobeFilter(categoryIds = setOf(sportswear.id))))
        assertEquals(listOf(3L, 1L), ids(WardrobeFilter(categoryIds = setOf(sportswear.id, shirt.id))))
    }

    @Test
    fun `liked only`() {
        assertEquals(listOf(3L, 2L), ids(WardrobeFilter(likedOnly = true)))
    }

    @Test
    fun `rating sort puts unrated last`() {
        assertEquals(listOf(3L, 1L, 2L), ids(WardrobeFilter(sort = WardrobeSort.RATING)))
    }

    @Test
    fun `category sort follows the category order`() {
        assertEquals(listOf(3L, 2L, 1L), ids(WardrobeFilter(sort = WardrobeSort.CATEGORY)))
    }

    @Test
    fun `oldest first`() {
        assertEquals(listOf(1L, 2L, 3L), ids(WardrobeFilter(sort = WardrobeSort.OLDEST)))
    }

    @Test
    fun `most and least worn, ties broken by the last wear, never worn counts as least`() {
        val wears = mapOf(
            1L to WearSummary(3, LocalDate.of(2026, 11, 1)),
            3L to WearSummary(3, LocalDate.of(2026, 11, 18)),
        )
        fun sorted(sort: WardrobeSort) = applyFilter(all, categories, WardrobeFilter(sort = sort), wears).map { it.id }
        assertEquals(listOf(3L, 1L, 2L), sorted(WardrobeSort.MOST_WORN))
        assertEquals(listOf(2L, 3L, 1L), sorted(WardrobeSort.LEAST_WORN))
    }

    @Test
    fun `details filter like the rest, whatever their case`() {
        val old = blueShirt.copy(details = GarmentDetails(bought = "Second hand", tags = listOf("Summer")))
        val filter = WardrobeFilter().select(FilterKind.BOUGHT, setOf("second hand"))
        assertEquals(listOf(1L), applyFilter(listOf(old, blackPants), categories, filter).map { it.id })
        assertEquals(emptyList<Long>(), ids(WardrobeFilter().select(FilterKind.TAG, setOf("Summer"))))
    }

    @Test
    fun `choices count what they give with the other filters, and empty ones are left out`() {
        val choices = filterChoices(all, categories, WardrobeFilter(categoryIds = setOf(pants.id)))
        assertEquals(listOf("black" to 1, "blue" to 1), choices.getValue(FilterKind.COLOUR).map { it.key to it.count })
        // Within the same kind, the other choices stay, as picking them adds to what is shown.
        assertEquals(listOf("Pants" to 2, "Shirt" to 1), choices.getValue(FilterKind.CATEGORY).map { it.label to it.count })

        val black = filterChoices(all, categories, WardrobeFilter(colours = setOf(GarmentColour.BLACK)))
        assertEquals(listOf("Pants"), black.getValue(FilterKind.CATEGORY).map { it.label })
        assertEquals(false, FilterKind.SIZE in black)
    }

    @Test
    fun `a filter on something that is gone is dropped`() {
        val filter = WardrobeFilter(categoryIds = setOf(pants.id, 99)).select(FilterKind.TAG, setOf("Gone"))
        assertEquals(WardrobeFilter(categoryIds = setOf(pants.id)).select(FilterKind.TAG, emptySet()), filter.onlyExisting(all))
    }
}
