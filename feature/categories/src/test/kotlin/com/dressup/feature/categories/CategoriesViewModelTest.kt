package com.dressup.feature.categories

import com.dressup.core.data.CategoryNameResult
import com.dressup.core.data.CategoryRepository
import com.dressup.core.data.CutoutResult
import com.dressup.core.data.GarmentRepository
import com.dressup.core.model.Category
import com.dressup.core.model.CategoryChange
import com.dressup.core.model.Garment
import com.dressup.core.model.GarmentAspect
import com.dressup.core.model.GarmentDraft
import com.dressup.core.model.GarmentField
import com.dressup.core.model.RatingChange
import com.dressup.core.model.PictureChange
import com.dressup.core.model.Ratings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CategoriesViewModelTest {
    private val categories = FakeCategories()

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.viewModel(): CategoriesViewModel {
        val vm = CategoriesViewModel(categories, FakeGarments)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
        return vm
    }

    @Test
    fun `just removing asks for a category only when a garment would have none`() = runTest {
        val vm = viewModel()
        vm.open(CategoriesDialog.Remove(setOf(SIZE)))
        vm.justRemove(setOf(SIZE))
        assertEquals(listOf(setOf(SIZE) to CategoryChange.Remove()), categories.changes)

        vm.open(CategoriesDialog.Remove(setOf(PANTS)))
        vm.justRemove(setOf(PANTS))
        assertTrue(vm.uiState.value.dialog is CategoriesDialog.PickReplacement)
        assertEquals(1, categories.changes.size) // nothing yet

        vm.pickTarget(SHIRT)
        vm.confirm()
        assertEquals(setOf(PANTS) to CategoryChange.Remove(SHIRT), categories.changes.last())
    }

    @Test
    fun `the picker closing after a pick keeps the confirmation open`() = runTest {
        val vm = viewModel()
        val picker = CategoriesDialog.PickTarget(setOf(PANTS))
        vm.open(picker)
        vm.pickTarget(SHIRT)
        vm.cancelPick(picker)
        assertEquals(CategoriesDialog.ConfirmMove(setOf(PANTS), SHIRT), vm.uiState.value.dialog)
        assertTrue(categories.changes.isEmpty())

        vm.confirm()
        assertEquals(setOf(PANTS) to CategoryChange.MoveTo(SHIRT), categories.changes.single())
        assertNull(vm.uiState.value.dialog)
    }

    @Test
    fun `turning into a size starts from the name, and is never blank`() = runTest {
        val vm = viewModel()
        vm.startTurnInto(setOf(SIZE))
        vm.setValue("  ")
        vm.confirm()
        assertTrue(categories.changes.isEmpty())

        vm.setField(GarmentField.TAG)
        vm.setField(GarmentField.SIZE)
        vm.confirm()
        assertEquals(setOf(SIZE) to CategoryChange.TurnInto(GarmentField.SIZE, mapOf(SIZE to "7")), categories.changes.single())
    }

    @Test
    fun `turning a category no garment uses does nothing, so it isn't deleted on the sly`() = runTest {
        val vm = viewModel()
        vm.startTurnInto(setOf(SHIRT))
        vm.confirm()
        assertTrue(categories.changes.isEmpty())
    }

    @Test
    fun `while selecting, unused categories come first`() = runTest {
        val vm = viewModel()
        assertEquals(listOf("Pants", "Shirt", "Size 7"), vm.uiState.value.rows.map { it.category.name })
        vm.startSelecting()
        assertEquals(listOf("Shirt", "Pants", "Size 7"), vm.uiState.value.rows.map { it.category.name })
    }

    private class FakeCategories : CategoryRepository {
        val changes = mutableListOf<Pair<Set<Long>, CategoryChange>>()
        override val categories: Flow<List<Category>> = MutableStateFlow(
            listOf(Category(PANTS, "Pants", true, false), Category(SHIRT, "Shirt", true, false), Category(SIZE, "Size 7", false, false)),
        )
        override suspend fun add(name: String) = CategoryNameResult.Blank
        override suspend fun rename(id: Long, name: String) = CategoryNameResult.Blank
        override suspend fun setHidden(id: Long, hidden: Boolean) = Unit
        override suspend fun change(ids: Set<Long>, change: CategoryChange) { changes += ids to change }
    }

    private object FakeGarments : GarmentRepository {
        override val garments: Flow<List<Garment>> = MutableStateFlow(
            listOf(
                Garment(1, null, null, listOf(PANTS), emptyList(), null, null, Ratings(), 0),
                Garment(2, null, null, listOf(PANTS, SIZE), emptyList(), null, null, Ratings(), 0),
            ),
        )
        override val canCutOut = false
        override fun garment(id: Long): Flow<Garment?> = MutableStateFlow(null)
        override suspend fun save(draft: GarmentDraft) = 0L
        override suspend fun rate(id: Long, change: RatingChange<GarmentAspect>) = Unit
        override suspend fun cutOut(id: Long, photo: String) = CutoutResult.FAILED
        override suspend fun changePictures(id: Long, change: PictureChange) = Unit
        override suspend fun delete(id: Long) = Unit
    }

    private companion object {
        const val PANTS = 1L
        const val SHIRT = 2L
        const val SIZE = 3L
    }
}
