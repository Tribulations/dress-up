package com.dressup.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SuggestionsTest {
    private val jeans = Category(1, "Jeans", builtIn = true, hidden = false)
    private val sweater = Category(2, "Sweater", builtIn = true, hidden = false)
    private val sport = Category(3, "Sportswear", builtIn = false, hidden = false)
    private val hidden = Category(4, "Hidden", builtIn = false, hidden = true)
    private val all = listOf(jeans, sweater, sport, hidden)

    private fun garment(vararg categories: Category, details: GarmentDetails = GarmentDetails()) =
        Garment(0, null, null, categories.map { it.id }, emptyList(), null, null, Ratings(), 0, details)

    private fun context(name: String = "", picked: List<Category> = emptyList(), details: GarmentDetails = GarmentDetails(), others: List<Garment>) =
        SuggestionContext(name, picked.map { it.id }, details, others)

    @Test
    fun `the name's categories come first, and hidden ones never`() {
        val others = List(9) { garment(sweater) } + garment(hidden)
        val suggested = suggestCategories(context("Blue Levi's jeans", others = others), all)
        assertEquals(jeans, suggested.first())
        assertFalse(hidden in suggested)
    }

    @Test
    fun `with something picked only what went with it before is suggested`() {
        val others = listOf(garment(sweater, sport), garment(jeans))
        assertEquals(listOf(sport), suggestCategories(context(picked = listOf(sweater), others = others), all))
    }

    @Test
    fun `sizes come from the same kind of garment only`() {
        val others = listOf(garment(jeans, details = GarmentDetails(size = "W32")), garment(sweater, details = GarmentDetails(size = "L")))
        assertEquals(listOf("W32"), suggestValues(context(picked = listOf(jeans), others = others), GarmentField.SIZE))
        assertTrue(suggestValues(context(others = others), GarmentField.SIZE).isEmpty())
    }

    @Test
    fun `the brand in the name wins, and nothing is suggested once one is set`() {
        val old = List(8) { garment(sweater, details = GarmentDetails(brand = "Common")) } + garment(sweater, details = GarmentDetails(brand = "Levi's"))
        assertEquals("Levi's", suggestValues(context("My levi's", others = old), GarmentField.BRAND).first())
        assertTrue(suggestValues(context("My levi's", details = GarmentDetails(brand = "X"), others = old), GarmentField.BRAND).isEmpty())
    }

    @Test
    fun `tags already on the garment aren't suggested again`() {
        val others = listOf(garment(jeans, details = GarmentDetails(tags = listOf("Summer", "Party"))))
        assertEquals(listOf("Party"), suggestValues(context(details = GarmentDetails(tags = listOf("summer")), others = others), GarmentField.TAG))
    }

    @Test
    fun `details are cleaned, single values replaced and sizes ordered`() {
        assertEquals(GarmentDetails(size = "7", tags = listOf("Party wear")), GarmentDetails(" 7 ", " ", null, listOf("Party  wear", "party wear", "")).cleaned())
        assertEquals("8", GarmentDetails(size = "7").plus(GarmentField.SIZE, "8").size)
        assertEquals(listOf("S", "M", "XL", "7", "42", "W32"), listOf("42", "W32", "XL", "7", "M", "S").sortedWith(sizeOrder))
    }
}
