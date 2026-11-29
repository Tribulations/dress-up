package com.dressup.core.data

import androidx.room.withTransaction
import com.dressup.core.data.db.CategoryEntity
import com.dressup.core.data.db.DressUpDatabase
import com.dressup.core.model.Category
import com.dressup.core.model.CategoryChange
import com.dressup.core.model.planCategoryChange
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

interface CategoryRepository {
    /** All categories, hidden ones included: built-in first, then the user's own alphabetically. */
    val categories: Flow<List<Category>>

    suspend fun add(name: String): CategoryNameResult

    /** Renames one of the user's own categories. Built-in ones can't be renamed. */
    suspend fun rename(id: Long, name: String): CategoryNameResult

    suspend fun setHidden(id: Long, hidden: Boolean)

    /**
     * Takes the categories in [ids] away from their garments, as [change] says, in one go. Afterwards the ones no
     * garment uses are deleted, or hidden when they are built-in; the ones some garment had to keep stay.
     */
    suspend fun change(ids: Set<Long>, change: CategoryChange)
}

sealed interface CategoryNameResult {
    data class Saved(val id: Long) : CategoryNameResult
    data object Blank : CategoryNameResult
    data object Duplicate : CategoryNameResult
}

/** The longest category name we accept; longer ones don't fit on a chip. */
const val MAX_CATEGORY_NAME_LENGTH = 30

internal class RoomCategoryRepository(private val database: DressUpDatabase) : CategoryRepository {
    private val dao = database.categoryDao()
    private val garmentDao = database.garmentDao()

    override val categories: Flow<List<Category>> = dao.observeAll().map { list -> list.map { it.toModel() } }

    override suspend fun add(name: String): CategoryNameResult {
        val clean = cleanName(name)
        validate(clean, exceptId = NO_ID)?.let { return it }
        val id = dao.insert(CategoryEntity(name = clean, builtInKey = null, hidden = false, sortOrder = 0))
        return CategoryNameResult.Saved(id)
    }

    override suspend fun rename(id: Long, name: String): CategoryNameResult {
        val clean = cleanName(name)
        validate(clean, exceptId = id)?.let { return it }
        dao.rename(id, clean)
        return CategoryNameResult.Saved(id)
    }

    override suspend fun setHidden(id: Long, hidden: Boolean) = dao.setHidden(id, hidden)

    override suspend fun change(ids: Set<Long>, change: CategoryChange) = database.withTransaction {
        planCategoryChange(garmentDao.getAll().map { it.toModel() }, ids, change).changed.forEach { garment ->
            garmentDao.setCategories(garment.id, garment.categoryIds)
            garmentDao.setDetails(garment.id, garment.details)
        }
        ids.forEach { id ->
            val category = dao.get(id)
            if (category != null && dao.garmentCount(id) == 0) {
                if (category.builtInKey == null) dao.delete(id) else dao.setHidden(id, true)
            }
        }
    }

    private suspend fun validate(name: String, exceptId: Long): CategoryNameResult? = when {
        name.isEmpty() -> CategoryNameResult.Blank
        dao.countWithName(name, exceptId) > 0 -> CategoryNameResult.Duplicate
        else -> null
    }

    private companion object {
        const val NO_ID = -1L
    }
}

internal fun cleanName(name: String): String = name.trim().replace(Regex("\\s+"), " ").take(MAX_CATEGORY_NAME_LENGTH)
