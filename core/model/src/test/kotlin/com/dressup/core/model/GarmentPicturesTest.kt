package com.dressup.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GarmentPicturesTest {
    private val a = GarmentPicture("a.jpg", "a.webp")
    private val b = GarmentPicture("b.jpg")
    private val c = GarmentPicture("c.jpg", "c.webp")
    private val all = listOf(a, b, c)

    @Test
    fun `added photos go last, so the first one added is the primary`() {
        assertEquals(listOf(b), emptyList<GarmentPicture>().changed(PictureChange.Add(listOf("b.jpg"))))
        assertEquals(listOf("a.jpg", "b.jpg", "c.jpg", "d.jpg"), all.changed(PictureChange.Add(listOf("d.jpg"))).map { it.photo })
    }

    @Test
    fun `no more than the limit are added`() {
        val full = all.changed(PictureChange.Add((1..20).map { "$it.jpg" }))
        assertEquals(MAX_GARMENT_PHOTOS, full.size)
        assertEquals(all, full.take(3))
    }

    @Test
    fun `adding never drops photos a garment already has`() {
        val many = (1..12).map { GarmentPicture("$it.jpg") }
        assertEquals(many, many.changed(PictureChange.Add(listOf("new.jpg"))))
    }

    @Test
    fun `the old primary comes second, and every photo keeps its cut-out`() {
        assertEquals(listOf(c, a, b), all.changed(PictureChange.MakePrimary("c.jpg")))
        assertEquals(all, all.changed(PictureChange.MakePrimary("gone.jpg")))
    }

    @Test
    fun `deleting the primary makes the next one primary`() {
        assertEquals(listOf(b, c), all.changed(PictureChange.Delete("a.jpg")))
        assertEquals(emptyList<GarmentPicture>(), listOf(a).changed(PictureChange.Delete("a.jpg")))
    }

    @Test
    fun `a cut-out is set on its own photo only, and not on one that is gone`() {
        assertEquals(listOf(a, b.copy(cutout = "b.webp"), c), all.changed(PictureChange.SetCutout("b.jpg", "b.webp")))
        assertEquals(all, all.changed(PictureChange.SetCutout("gone.jpg", "x.webp")))
    }

    @Test
    fun `a primary cut-out swapped for a photo with its background is noticed`() {
        assertTrue(listOf(b, a).lostPrimaryCutout(listOf(a, b)))
        assertFalse(listOf(c, a).lostPrimaryCutout(listOf(a, c)))
        assertFalse(emptyList<GarmentPicture>().lostPrimaryCutout(listOf(a)))
    }

    @Test
    fun `only files no picture uses any more are unused`() {
        assertEquals(setOf("a.jpg", "a.webp"), listOf(b, c).unusedFiles(all))
        assertEquals(setOf("a.webp"), listOf(a.copy(cutout = null), b, c).unusedFiles(all))
        assertEquals(emptySet<String>(), all.changed(PictureChange.MakePrimary("c.jpg")).unusedFiles(all))
        // A garment that only had a cut-out file keeps it when it becomes the photo.
        assertEquals(emptySet<String>(), listOf(GarmentPicture("a.webp")).unusedFiles(listOf(GarmentPicture("a.webp", "a.webp"))))
    }
}
