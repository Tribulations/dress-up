package com.dressup.feature.garment

import android.net.Uri
import com.dressup.core.data.CategoryNameResult
import com.dressup.core.data.CategoryRepository
import com.dressup.core.data.CutoutResult
import com.dressup.core.data.photo.PhotoStorage
import com.dressup.core.model.Category
import com.dressup.core.model.CategoryChange
import com.dressup.core.model.GarmentAspect
import com.dressup.core.model.GarmentPicture
import com.dressup.core.model.Rating
import com.dressup.core.model.RatingChange
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import com.dressup.core.model.DiaryEntry
import com.dressup.core.model.WearSummary
import com.dressup.core.model.summary
import java.time.LocalDate
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class GarmentDetailViewModelTest {
    private val garments = FakeGarments()
    private val diary = FakeDiary()
    private val categories = object : CategoryRepository {
        override val categories: Flow<List<Category>> = MutableStateFlow(listOf(SWEATER, SPORTSWEAR))
        override suspend fun add(name: String) = CategoryNameResult.Blank
        override suspend fun rename(id: Long, name: String) = CategoryNameResult.Blank
        override suspend fun setHidden(id: Long, hidden: Boolean) = Unit
        override suspend fun change(ids: Set<Long>, change: CategoryChange) = Unit
    }
    private val photos = object : PhotoStorage {
        override fun newCaptureUri(): Uri = error("not used")
        override suspend fun import(source: Uri): Result<String> = error("not used")
        override fun file(fileName: String) = File(fileName)
        override suspend fun delete(fileName: String) = Unit
        override suspend fun deleteAllExcept(keep: Set<String>) = Unit
    }

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScopeHolder.loaded() = vm.uiState.value as GarmentDetailUiState.Loaded

    private class TestScopeHolder(val vm: GarmentDetailViewModel)

    private fun kotlinx.coroutines.test.TestScope.detail(): TestScopeHolder {
        val vm = GarmentDetailViewModel(1, garments, categories, photos, diary)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
        return TestScopeHolder(vm)
    }

    @Test
    fun `the name is the title and all categories the subtitle, without a name the main category is the title`() = runTest {
        garments.items.value = listOf(testGarment(1, listOf(SWEATER.id, SPORTSWEAR.id)).copy(name = "Coola favvis tröjan"))
        val page = detail()
        assertEquals("Coola favvis tröjan", page.loaded().title)
        assertEquals("Sweater · Sportswear", page.loaded().subtitle)

        garments.items.value = listOf(testGarment(1, listOf(SWEATER.id, SPORTSWEAR.id)))
        assertEquals("Sweater", page.loaded().title)
    }

    @Test
    fun `aspect ratings and the review are saved and can be cleared`() = runTest {
        garments.items.value = listOf(testGarment(1, listOf(SWEATER.id)))
        val page = detail()
        page.vm.rate(RatingChange.OfAspect(GarmentAspect.FIT, Rating(8)))
        page.vm.rate(RatingChange.Review("  Warm and soft  "))
        assertEquals(Rating(8), page.loaded().garment.ratings.aspects[GarmentAspect.FIT])
        assertEquals("Warm and soft", page.loaded().garment.ratings.review)

        page.vm.rate(RatingChange.OfAspect(GarmentAspect.FIT, null))
        page.vm.rate(RatingChange.Review("   "))
        assertTrue(page.loaded().garment.ratings.aspects.isEmpty())
        assertNull(page.loaded().garment.ratings.review)
    }

    @Test
    fun `a cut-out replaces the photo on the page, and the original can be brought back`() = runTest {
        garments.items.value = listOf(testGarment(1, listOf(SWEATER.id), photo = "photo.jpg"))
        val page = detail()
        assertTrue(page.loaded().canCutOut)
        assertEquals(File("photo.jpg"), page.loaded().pictures.first().file)

        page.vm.cutOut("photo.jpg")
        assertTrue(page.loaded().pictures.first().isCutout)
        assertEquals(File("cutout.webp"), page.loaded().pictures.first().file)

        page.vm.useOriginalPhoto("photo.jpg")
        assertFalse(page.loaded().pictures.first().isCutout)
        assertEquals(File("photo.jpg"), page.loaded().pictures.first().file)
    }

    @Test
    fun `a failed cut-out says why, and there is nothing to cut out without a photo`() = runTest {
        garments.items.value = listOf(testGarment(1, listOf(SWEATER.id), photo = "photo.jpg"))
        garments.cutoutResult = CutoutResult.NOTHING_FOUND
        val page = detail()
        page.vm.cutOut("photo.jpg")
        assertEquals(DetailMessage.NOTHING_FOUND, page.loaded().message)
        assertNull(page.loaded().cuttingOut)
        page.vm.messageShown()
        assertNull(page.loaded().message)

        garments.items.value = listOf(testGarment(1, listOf(SWEATER.id), photo = null))
        assertTrue(page.loaded().pictures.isEmpty())
    }

    private fun garmentWith(vararg pictures: GarmentPicture) {
        garments.items.value = listOf(testGarment(1, listOf(SWEATER.id)).withPictures(pictures.toList()))
    }

    private fun TestScopeHolder.photos() = loaded().pictures.map { it.photo }

    @Test
    fun `the primary photo can be changed, and the page offers to remove its background`() = runTest {
        garmentWith(GarmentPicture("a.jpg", "a.webp"), GarmentPicture("b.jpg"), GarmentPicture("c.jpg", "c.webp"))
        val page = detail()
        page.vm.makePrimary("c.jpg")
        assertEquals(listOf("c.jpg", "a.jpg", "b.jpg"), page.photos())
        assertNull(page.loaded().message) // it has a cut-out too

        page.vm.makePrimary("b.jpg")
        assertEquals(listOf("b.jpg", "c.jpg", "a.jpg"), page.photos())
        assertEquals(DetailMessage.PRIMARY_HAS_BACKGROUND, page.loaded().message)

        page.vm.cutOutPrimary()
        assertTrue(page.loaded().pictures.first().isCutout)
        assertEquals(File("c.webp"), page.loaded().pictures[1].file)
    }

    @Test
    fun `going back to the original photo is not warned about`() = runTest {
        garmentWith(GarmentPicture("a.jpg", "a.webp"), GarmentPicture("b.jpg"))
        val page = detail()
        page.vm.useOriginalPhoto("a.jpg")
        assertNull(page.loaded().message)
    }

    @Test
    fun `deleting the primary photo makes the next one primary`() = runTest {
        garmentWith(GarmentPicture("a.jpg"), GarmentPicture("b.jpg"))
        val page = detail()
        page.vm.deletePhoto("a.jpg")
        assertEquals(listOf("b.jpg"), page.photos())
        page.vm.deletePhoto("b.jpg")
        assertTrue(page.loaded().pictures.isEmpty())
    }

    private companion object {
        val SWEATER = Category(id = 1, name = "Sweater", builtIn = true, hidden = false)
        val SPORTSWEAR = Category(id = 2, name = "Sportswear", builtIn = false, hidden = false)
    }

    @Test
    fun `the page lists the diary entries the garment was worn in, newest first`() = runTest {
        garments.items.value = listOf(testGarment(1, listOf(SWEATER.id)))
        diary.items.value = listOf(
            DiaryEntry(3, LocalDate.of(2026, 11, 18), outfitId = 5, garmentIds = listOf(1, 2), occasion = "Office", note = null, createdAtMillis = 0),
            DiaryEntry(2, LocalDate.of(2026, 11, 10), outfitId = null, garmentIds = listOf(2), occasion = null, note = null, createdAtMillis = 0),
            DiaryEntry(1, LocalDate.of(2025, 12, 24), outfitId = null, garmentIds = listOf(1), occasion = "Christmas Eve", note = null, createdAtMillis = 0),
        )
        val page = detail()
        assertEquals(listOf(3L, 1L), page.loaded().wears.map { it.id })
        assertEquals(WearSummary(2, LocalDate.of(2026, 11, 18)), page.loaded().wears.summary())
    }
}
