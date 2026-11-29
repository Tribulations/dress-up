package com.dressup.core.model

import com.dressup.core.model.CategoryChange.MoveTo
import com.dressup.core.model.CategoryChange.Remove
import com.dressup.core.model.CategoryChange.TurnInto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CategoryChangeTest {
    private val sweater = 1L
    private val sweaters = 2L
    private val sizeSeven = 3L
    private val sizeEight = 4L

    private fun garment(id: Long, vararg categories: Long, details: GarmentDetails = GarmentDetails()) =
        Garment(id, null, null, categories.toList(), emptyList(), null, null, Ratings(), 0, details)

    @Test
    fun `moving keeps the place, so a main category is replaced by a main category`() {
        val plan = planCategoryChange(listOf(garment(1, sweaters, 9), garment(2, 9)), setOf(sweaters), MoveTo(sweater))
        assertEquals(listOf(listOf(sweater, 9L)), plan.changed.map { it.categoryIds })
    }

    @Test
    fun `merging into a category the garment already has doesn't double it`() {
        val plan = planCategoryChange(listOf(garment(1, sweater, sweaters)), setOf(sweaters), MoveTo(sweater))
        assertEquals(listOf(sweater), plan.changed.single().categoryIds)
    }

    @Test
    fun `a garment's last category is only removed with a replacement`() {
        val garments = listOf(garment(1, sweaters), garment(2, 9, sweaters))
        val without = planCategoryChange(garments, setOf(sweaters), Remove())
        assertEquals(listOf(2L), without.changed.map { it.id })
        assertEquals(listOf(1L), without.needCategory.map { it.id })

        val with = planCategoryChange(garments, setOf(sweaters), Remove(sweater))
        assertEquals(listOf(listOf(sweater), listOf(9L)), with.changed.map { it.categoryIds })
        assertTrue(with.needCategory.isEmpty())
    }

    @Test
    fun `turning several categories into sizes gives each garment its own`() {
        val turn = TurnInto(GarmentField.SIZE, mapOf(sizeSeven to "7", sizeEight to "8"))
        val plan = planCategoryChange(listOf(garment(1, 9, sizeSeven), garment(2, 9, sizeEight)), setOf(sizeSeven, sizeEight), turn)
        assertEquals(listOf("7", "8"), plan.changed.map { it.details.size })
        assertTrue(plan.changed.all { it.categoryIds == listOf(9L) })
    }

    @Test
    fun `a garment with two sizes, or another size already, is left alone`() {
        val turn = TurnInto(GarmentField.SIZE, mapOf(sizeSeven to "7", sizeEight to "8"))
        val both = garment(1, 9, sizeSeven, sizeEight)
        val other = garment(2, 9, sizeSeven, details = GarmentDetails(size = "M"))
        val plan = planCategoryChange(listOf(both, other), setOf(sizeSeven, sizeEight), turn)
        assertEquals(listOf(both, other), plan.conflicts)

        val overwritten = planCategoryChange(listOf(both, other), setOf(sizeSeven, sizeEight), turn.copy(overwrite = true))
        assertEquals(listOf("7"), overwritten.changed.map { it.details.size })
        assertEquals(listOf(both), overwritten.conflicts)
    }

    @Test
    fun `a blank value is never turned into, and tags add up`() {
        val blank = planCategoryChange(listOf(garment(1, 9, sizeSeven)), setOf(sizeSeven), TurnInto(GarmentField.TAG, mapOf(sizeSeven to " ")))
        assertTrue(blank.changed.isEmpty())

        val tags = TurnInto(GarmentField.TAG, mapOf(sizeSeven to "Wool", sizeEight to "Party"))
        val tagged = garment(1, 9, sizeSeven, sizeEight, details = GarmentDetails(tags = listOf("wool")))
        assertEquals(listOf("wool", "Party"), planCategoryChange(listOf(tagged), setOf(sizeSeven, sizeEight), tags).changed.single().details.tags)
    }

    @Test
    fun `size seven is the size seven`() {
        assertEquals("7", suggestedValue("Size 7", GarmentField.SIZE))
        assertEquals("XL", suggestedValue("storlek XL", GarmentField.SIZE))
        assertEquals("Size 7", suggestedValue("Size 7", GarmentField.TAG))
        assertEquals("Sized up", suggestedValue("Sized up", GarmentField.SIZE))
    }

    @Test
    fun `the field is guessed from the names, and is a tag when unsure`() {
        assertEquals(GarmentField.SIZE, suggestedField(listOf("Size 7", "XL", "42", "W32 L34", "7,5")))
        assertEquals(GarmentField.BOUGHT, suggestedField(listOf("Second hand")))
        assertEquals(GarmentField.TAG, suggestedField(listOf("Size 7", "Second hand")))
        assertEquals(GarmentField.TAG, suggestedField(listOf("Wool")))
        assertEquals(GarmentField.TAG, suggestedField(emptyList()))
    }
}
