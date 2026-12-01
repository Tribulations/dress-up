package com.dressup.feature.garment

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import com.dressup.core.data.CategoryNameResult
import com.dressup.core.data.CategoryRepository
import com.dressup.core.data.photo.PhotoStorage
import com.dressup.core.model.Category
import com.dressup.core.model.CategoryChange
import com.dressup.core.model.GarmentColour
import com.dressup.core.model.GarmentDetails
import com.dressup.core.model.GarmentField
import com.dressup.core.model.GarmentDraft
import com.dressup.core.model.GarmentPicture
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class GarmentEditorViewModelTest {
    private val garments = FakeGarments()
    private val categories = FakeCategories()
    private val photos = FakePhotos()

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun editor(id: Long? = null, saved: SavedStateHandle = SavedStateHandle()) =
        GarmentEditorViewModel(id, saved, garments, categories, photos)

    @Test
    fun `a new garment can only be saved once a category is chosen`() = runTest {
        val vm = editor()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
        assertFalse(vm.uiState.value.canSave)

        vm.toggleCategory(PANTS.id)
        assertTrue(vm.uiState.value.canSave)

        vm.toggleCategory(PANTS.id) // unpicked again
        assertFalse(vm.uiState.value.canSave)
    }

    @Test
    fun `saving a new garment saves its name, description, categories and colours in the order picked`() = runTest {
        val vm = editor()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
        vm.setName("Coola favvis tröjan")
        vm.setDescription("Lambswool")
        vm.toggleCategory(SHIRT.id)
        vm.toggleCategory(PANTS.id)
        vm.toggleColour(GarmentColour.NAVY)
        vm.toggleColour(GarmentColour.RED)
        vm.toggleColour(GarmentColour.BLUE)
        vm.toggleColour(GarmentColour.RED) // tapped again: taken away
        vm.save()

        assertEquals(
            GarmentDraft(
                null, "Coola favvis tröjan", "Lambswool", listOf(SHIRT.id, PANTS.id), listOf(GarmentColour.NAVY, GarmentColour.BLUE), emptyList(),
            ),
            garments.savedDrafts.single(),
        )
        assertEquals(1L, vm.uiState.value.savedGarmentId)
    }

    @Test
    fun `editing loads the garment, and removing its photo never deletes the file before saving`() = runTest {
        garments.items.value = listOf(garment(id = 7, photo = "original.jpg"))
        val vm = editor(id = 7)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
        assertEquals(listOf(PANTS.id, SHIRT.id), vm.uiState.value.selectedCategoryIds)
        assertEquals("Old jeans", vm.uiState.value.name)

        vm.removePhoto("original.jpg")
        assertTrue(photos.deleted.isEmpty())
    }

    @Test
    fun `hidden categories are not suggested`() = runTest {
        categories.items.value = listOf(PANTS.copy(hidden = true), SHIRT)
        val vm = editor()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
        assertEquals(listOf(SHIRT), vm.uiState.value.suggestedCategories)
    }

    @Test
    fun `the inputs survive the app being stopped during a camera trip`() = runTest {
        val saved = SavedStateHandle()
        val first = editor(saved = saved)
        first.toggleCategory(SHIRT.id)
        first.toggleCategory(PANTS.id)
        first.setName("Rain jacket")
        first.toggleColour(GarmentColour.RED)
        first.toggleColour(GarmentColour.MULTI)

        val restored = editor(saved = saved)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { restored.uiState.collect {} }
        assertEquals(listOf(SHIRT.id, PANTS.id), restored.uiState.value.selectedCategoryIds)
        assertEquals("Rain jacket", restored.uiState.value.name)
        assertEquals(listOf(GarmentColour.RED, GarmentColour.MULTI), restored.uiState.value.colours)

        restored.clearColours()
        assertEquals(emptyList<GarmentColour>(), restored.uiState.value.colours)
    }

    @Test
    fun `a new category from the editor is selected`() = runTest {
        val vm = editor()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
        vm.addCategory("Rain gear")

        assertEquals(listOf(categories.items.value.first { it.name == "Rain gear" }.id), vm.uiState.value.selectedCategoryIds)
    }

    @Test
    fun `creating a category that exists, even hidden, picks it`() = runTest {
        val vm = editor()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
        categories.items.value += Category(9, "Rain gear", builtIn = false, hidden = true)
        vm.addCategory(" rain  gear ")

        assertEquals(listOf(9L), vm.uiState.value.selectedCategoryIds)
    }

    @Test
    fun `another picked category can become the main one`() = runTest {
        val vm = editor()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
        vm.toggleCategory(PANTS.id)
        vm.toggleCategory(SHIRT.id)
        vm.makeMain(SHIRT.id)

        assertEquals(listOf(SHIRT.id, PANTS.id), vm.uiState.value.selectedCategoryIds)
    }

    @Test
    fun `details toggle, and a new size replaces the old one`() = runTest {
        val vm = editor()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
        vm.toggleValue(GarmentField.SIZE, "7")
        vm.toggleValue(GarmentField.SIZE, "8")
        vm.toggleValue(GarmentField.TAG, "Wool")
        vm.toggleValue(GarmentField.BOUGHT, "Second hand")
        vm.toggleValue(GarmentField.BOUGHT, "Second hand")

        assertEquals(GarmentDetails(size = "8", tags = listOf("Wool")), vm.uiState.value.details)
    }

    @Test
    fun `photos are rearranged in the draft, and only saving changes the garment`() = runTest {
        val before = listOf(GarmentPicture("a.jpg", "a.webp"), GarmentPicture("b.jpg"), GarmentPicture("c.jpg"))
        garments.items.value = listOf(garment(7, null).withPictures(before))
        val vm = editor(id = 7)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
        assertEquals("a.jpg", vm.uiState.value.shownPicture?.photo)

        vm.makePrimary("c.jpg")
        assertTrue(vm.uiState.value.lostPrimaryCutout)
        vm.removePhoto("c.jpg")
        assertEquals("a.jpg", vm.uiState.value.shownPicture?.photo)
        assertFalse(vm.uiState.value.lostPrimaryCutout)
        vm.makePrimary("b.jpg")
        assertEquals(before, garments.items.value.single().pictures)
        assertTrue(photos.deleted.isEmpty())

        vm.save()
        assertEquals(listOf("b.jpg", "a.jpg"), garments.savedDrafts.single().photos)
    }

    @Test
    fun `new photos go last, survive a stop of the app, and are deleted at once when removed unsaved`() = runTest {
        val saved = SavedStateHandle()
        garments.items.value = listOf(garment(7, "original.jpg"))
        val first = editor(id = 7, saved = saved)
        first.addPhotos(listOf(Uri.EMPTY, Uri.EMPTY))

        val vm = editor(id = 7, saved = saved)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
        assertEquals(listOf("original.jpg", "new1.jpg", "new2.jpg"), vm.uiState.value.pictures.map { it.photo })
        assertEquals("new2.jpg", vm.uiState.value.shownPicture?.photo)

        vm.removePhoto("new2.jpg")
        assertEquals(listOf("new2.jpg"), photos.deleted)
        assertEquals("new1.jpg", vm.uiState.value.shownPicture?.photo)
    }

    @Test
    fun `photos over the limit are not imported, and one that fails doesn't stop the others`() = runTest {
        val vm = editor()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
        vm.addPhotos(List(12) { Uri.EMPTY })
        assertEquals(10, vm.uiState.value.pictures.size)
        assertEquals(10, photos.imports)
        assertEquals(EditorMessage.PHOTO_LIMIT, vm.uiState.value.message)

        repeat(3) { vm.removePhoto("new${it + 1}.jpg") }
        photos.failOn = 12
        vm.addPhotos(List(3) { Uri.EMPTY })
        assertEquals(9, vm.uiState.value.pictures.size)
        assertEquals(EditorMessage.PHOTO_FAILED, vm.uiState.value.message)
    }

    private fun garment(id: Long, photo: String?) =
        testGarment(id, categoryIds = listOf(PANTS.id, SHIRT.id), photo = photo).copy(name = "Old jeans")

    private companion object {
        val PANTS = Category(id = 1, name = "Pants", builtIn = true, hidden = false)
        val SHIRT = Category(id = 2, name = "Shirt", builtIn = true, hidden = false)
    }

    private class FakeCategories : CategoryRepository {
        val items = MutableStateFlow(listOf(PANTS, SHIRT))
        override val categories: Flow<List<Category>> = items
        override suspend fun add(name: String): CategoryNameResult {
            if (items.value.any { it.name.equals(name.trim().replace("  ", " "), ignoreCase = true) }) return CategoryNameResult.Duplicate
            val id = items.first().maxOf { it.id } + 1
            items.value = items.value + Category(id, name, builtIn = false, hidden = false)
            return CategoryNameResult.Saved(id)
        }
        override suspend fun rename(id: Long, name: String) = CategoryNameResult.Saved(id)
        override suspend fun setHidden(id: Long, hidden: Boolean) = Unit
        override suspend fun change(ids: Set<Long>, change: CategoryChange) = Unit
    }

    private class FakePhotos : PhotoStorage {
        val deleted = mutableListOf<String>()
        var imports = 0
        var failOn = 0
        override fun newCaptureUri(): Uri = error("not used in these tests")
        override suspend fun import(source: Uri): Result<String> {
            imports++
            return if (imports == failOn) Result.failure(java.io.IOException()) else Result.success("new$imports.jpg")
        }
        override fun file(fileName: String) = File(fileName)
        override suspend fun delete(fileName: String) { deleted += fileName }
        override suspend fun deleteAllExcept(keep: Set<String>) = Unit
    }
}
