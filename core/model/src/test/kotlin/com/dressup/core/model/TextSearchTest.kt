package com.dressup.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TextSearchTest {
    private val items = listOf("Warm sweater", "Sweater", "Sportswear", "Tröja", "Hat", "Bag", "Size 7", "Size 8")

    private fun search(query: String) = searchByText(items, query) { it }

    @Test
    fun `better matches come first`() = assertEquals(listOf("Sweater", "Warm sweater", "Sportswear"), search("swe"))

    @Test
    fun `accents, case and small typos don't matter`() {
        assertEquals(listOf("Tröja"), search("TROJA"))
        assertEquals(listOf("Sweater"), search("sweter"))
        assertTrue("Sweater" in search("swet")) // still typing
        assertTrue("Sweater" in search("Sweaters"))
    }

    @Test
    fun `short words and sizes must match for real`() {
        assertEquals(listOf("Size 7"), search("size 7"))
        assertTrue(search("cat").isEmpty())
    }

    @Test
    fun `a blank query shows everything`() = assertEquals(items, search("  "))

    @Test
    fun `a name mentions whole words, plural or not`() {
        assertTrue(mentions("Levi's jeans", "Jeans"))
        assertTrue(mentions("My old sweaters", "Sweater"))
        assertFalse(mentions("Shirtless", "Shirt"))
        assertFalse(mentions("", "Shirt"))
    }
}
