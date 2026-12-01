package com.dressup.core.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.dressup.core.data.RatingColumns
import com.dressup.core.model.GarmentDetails
import com.dressup.core.model.GarmentPicture
import kotlinx.coroutines.flow.Flow

@Dao
internal interface GarmentDao : RatingColumns {
    @Transaction
    @Query("SELECT * FROM garments ORDER BY createdAtMillis DESC, id DESC")
    fun observeAll(): Flow<List<GarmentWithDetails>>

    @Transaction
    @Query("SELECT * FROM garments WHERE id = :id")
    fun observe(id: Long): Flow<GarmentWithDetails?>

    @Query("SELECT * FROM garments WHERE id = :id")
    suspend fun get(id: Long): GarmentEntity?

    @Transaction
    @Query("SELECT * FROM garments WHERE id = :id")
    suspend fun getWithDetails(id: Long): GarmentWithDetails?

    @Insert
    suspend fun insert(garment: GarmentEntity): Long

    @Query("UPDATE garments SET name = :name, description = :description, colourKeys = :colourKeys WHERE id = :id")
    suspend fun updateDetails(id: Long, name: String?, description: String?, colourKeys: String?)

    @Query("UPDATE garments SET size = :size, brand = :brand, bought = :bought WHERE id = :id")
    suspend fun setSizeBrandBought(id: Long, size: String?, brand: String?, bought: String?)

    @Query("DELETE FROM garment_tags WHERE garmentId = :garmentId")
    suspend fun deleteTags(garmentId: Long)

    @Insert
    suspend fun insertTags(tags: List<GarmentTagEntity>)

    /** Replaces the garment's size, brand, bought and tags. Call in a transaction. */
    suspend fun setDetails(id: Long, details: GarmentDetails) {
        val clean = details.cleaned()
        setSizeBrandBought(id, clean.size, clean.brand, clean.bought)
        deleteTags(id)
        insertTags(clean.tags.mapIndexed { position, tag -> GarmentTagEntity(id, tag, position) })
    }

    /** Replaces the garment's categories, the main one first. Call in a transaction. */
    suspend fun setCategories(id: Long, categoryIds: List<Long>) {
        deleteCategories(id)
        insertCategories(categoryIds.distinct().mapIndexed { position, categoryId -> GarmentCategoryEntity(id, categoryId, position) })
    }

    @Query("UPDATE garments SET photoFileName = :photoFileName, cutoutFileName = :cutoutFileName WHERE id = :id")
    suspend fun setPrimaryPicture(id: Long, photoFileName: String?, cutoutFileName: String?)

    @Query("DELETE FROM garment_photos WHERE garmentId = :garmentId")
    suspend fun deletePhotos(garmentId: Long)

    @Insert
    suspend fun insertPhotos(photos: List<GarmentPhotoEntity>)

    /** Replaces the garment's pictures, the primary one first. Call in a transaction. */
    suspend fun setPictures(id: Long, pictures: List<GarmentPicture>) {
        val primary = pictures.firstOrNull()
        setPrimaryPicture(id, primary?.photo, primary?.cutout)
        setMorePictures(id, pictures.drop(1))
    }

    /** Replaces the pictures besides the primary one. Call in a transaction. */
    suspend fun setMorePictures(id: Long, pictures: List<GarmentPicture>) {
        deletePhotos(id)
        insertPhotos(pictures.mapIndexed { position, picture -> GarmentPhotoEntity(id, position, picture.photo, picture.cutout) })
    }

    @Query("UPDATE garments SET ratingHalfStars = :halfStars WHERE id = :id")
    override suspend fun setRating(id: Long, halfStars: Int?)

    @Query("UPDATE garments SET review = :review WHERE id = :id")
    override suspend fun setReview(id: Long, review: String?)

    @Query("UPDATE garments SET liked = :liked WHERE id = :id")
    override suspend fun setLiked(id: Long, liked: Boolean)

    @Query("DELETE FROM garments WHERE id = :id")
    suspend fun delete(id: Long)

    /**
     * Every picture file in use: garment photos and cut-outs, and outfit background images. The clean-up deletes every
     * other file, so a new column or table with picture files must be added here first.
     */
    @Query(
        "SELECT photoFileName FROM garments WHERE photoFileName IS NOT NULL " +
            "UNION SELECT cutoutFileName FROM garments WHERE cutoutFileName IS NOT NULL " +
            "UNION SELECT photoFileName FROM garment_photos " +
            "UNION SELECT cutoutFileName FROM garment_photos WHERE cutoutFileName IS NOT NULL " +
            "UNION SELECT backgroundFileName FROM outfits WHERE backgroundFileName IS NOT NULL",
    )
    suspend fun pictureFileNames(): List<String>

    @Query("DELETE FROM garment_categories WHERE garmentId = :garmentId")
    suspend fun deleteCategories(garmentId: Long)

    @Insert
    suspend fun insertCategories(links: List<GarmentCategoryEntity>)

    @Upsert
    suspend fun upsertAspectRating(rating: AspectRatingEntity)

    @Query("DELETE FROM garment_aspect_ratings WHERE garmentId = :garmentId AND aspectKey = :aspectKey")
    suspend fun deleteAspectRating(garmentId: Long, aspectKey: String)

    override suspend fun setAspectRating(id: Long, aspectKey: String, halfStars: Int?) {
        if (halfStars == null) deleteAspectRating(id, aspectKey) else upsertAspectRating(AspectRatingEntity(id, aspectKey, halfStars))
    }

    /** Everything, for an export. */
    @Transaction
    @Query("SELECT * FROM garments ORDER BY id")
    suspend fun getAll(): List<GarmentWithDetails>

    /** Only for refilling the test user's wardrobe ([com.dressup.core.data.testuser.TestWardrobe]). */
    @Query("DELETE FROM garments")
    suspend fun deleteAll()
}

@Dao
internal interface CategoryDao {
    /** Built-in categories first, in their shipped order, then the user's own alphabetically. */
    @Query("SELECT * FROM categories ORDER BY builtInKey IS NULL, sortOrder, name COLLATE NOCASE")
    fun observeAll(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories WHERE id = :id")
    suspend fun get(id: Long): CategoryEntity?

    @Query("SELECT COUNT(*) FROM categories WHERE name = :name COLLATE NOCASE AND id != :exceptId")
    suspend fun countWithName(name: String, exceptId: Long): Int

    @Insert
    suspend fun insert(category: CategoryEntity): Long

    @Query("UPDATE categories SET name = :name WHERE id = :id AND builtInKey IS NULL")
    suspend fun rename(id: Long, name: String)

    @Query("UPDATE categories SET hidden = :hidden WHERE id = :id")
    suspend fun setHidden(id: Long, hidden: Boolean)

    @Query("DELETE FROM categories WHERE id = :id AND builtInKey IS NULL")
    suspend fun delete(id: Long)

    @Query("SELECT COUNT(*) FROM garment_categories WHERE categoryId = :id")
    suspend fun garmentCount(id: Long): Int

    @Query("SELECT * FROM categories")
    suspend fun getAll(): List<CategoryEntity>

    /** Only for refilling the test user's wardrobe: removes the user's own categories (garments must be gone). */
    @Query("DELETE FROM categories WHERE builtInKey IS NULL")
    suspend fun deleteOwn()

    @Query("UPDATE categories SET hidden = 0")
    suspend fun showAll()
}

@Dao
internal interface OutfitDao : RatingColumns {
    @Transaction
    @Query("SELECT * FROM outfits ORDER BY createdAtMillis DESC, id DESC")
    fun observeAll(): Flow<List<OutfitWithItems>>

    @Transaction
    @Query("SELECT * FROM outfits WHERE id = :id")
    fun observe(id: Long): Flow<OutfitWithItems?>

    @Insert
    suspend fun insert(outfit: OutfitEntity): Long

    @Query(
        "UPDATE outfits SET name = :name, backgroundColourKey = :backgroundColourKey, " +
            "backgroundFileName = :backgroundFileName WHERE id = :id",
    )
    suspend fun updateDetails(id: Long, name: String?, backgroundColourKey: String?, backgroundFileName: String?)

    @Query("SELECT * FROM outfits WHERE id = :id")
    suspend fun get(id: Long): OutfitEntity?

    @Query("DELETE FROM outfit_items WHERE outfitId = :outfitId")
    suspend fun deleteItems(outfitId: Long)

    @Insert
    suspend fun insertItems(items: List<OutfitItemEntity>)

    @Query("DELETE FROM outfits WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("UPDATE outfits SET ratingHalfStars = :halfStars WHERE id = :id")
    override suspend fun setRating(id: Long, halfStars: Int?)

    @Query("UPDATE outfits SET review = :review WHERE id = :id")
    override suspend fun setReview(id: Long, review: String?)

    @Query("UPDATE outfits SET liked = :liked WHERE id = :id")
    override suspend fun setLiked(id: Long, liked: Boolean)

    @Upsert
    suspend fun upsertAspectRating(rating: OutfitAspectRatingEntity)

    @Query("DELETE FROM outfit_aspect_ratings WHERE outfitId = :outfitId AND aspectKey = :aspectKey")
    suspend fun deleteAspectRating(outfitId: Long, aspectKey: String)

    override suspend fun setAspectRating(id: Long, aspectKey: String, halfStars: Int?) {
        if (halfStars == null) deleteAspectRating(id, aspectKey) else upsertAspectRating(OutfitAspectRatingEntity(id, aspectKey, halfStars))
    }

    @Upsert
    suspend fun upsertAspectRatings(ratings: List<OutfitAspectRatingEntity>)

    @Transaction
    @Query("SELECT * FROM outfits ORDER BY id")
    suspend fun getAll(): List<OutfitWithItems>

    /** Only for refilling the test user's wardrobe. */
    @Query("DELETE FROM outfits")
    suspend fun deleteAll()
}

@Dao
internal interface DiaryDao {
    @Transaction
    @Query("SELECT * FROM diary_entries ORDER BY dateEpochDay DESC, createdAtMillis DESC, id DESC")
    fun observeAll(): Flow<List<DiaryEntryWithGarments>>

    @Transaction
    @Query("SELECT * FROM diary_entries WHERE id = :id")
    fun observe(id: Long): Flow<DiaryEntryWithGarments?>

    @Insert
    suspend fun insert(entry: DiaryEntryEntity): Long

    @Query(
        "UPDATE diary_entries SET dateEpochDay = :dateEpochDay, outfitId = :outfitId, occasion = :occasion, " +
            "note = :note WHERE id = :id",
    )
    suspend fun update(id: Long, dateEpochDay: Long, outfitId: Long?, occasion: String?, note: String?)

    @Query("DELETE FROM diary_entry_garments WHERE entryId = :entryId")
    suspend fun deleteGarments(entryId: Long)

    @Insert
    suspend fun insertGarments(garments: List<DiaryEntryGarmentEntity>)

    @Query("DELETE FROM diary_entries WHERE id = :id")
    suspend fun delete(id: Long)

    /** Occasions used before, the most recently worn first, for the editor's suggestions. */
    @Query(
        "SELECT occasion FROM diary_entries WHERE occasion IS NOT NULL GROUP BY occasion COLLATE NOCASE " +
            "ORDER BY MAX(dateEpochDay) DESC LIMIT :limit",
    )
    fun observeOccasions(limit: Int): Flow<List<String>>

    @Transaction
    @Query("SELECT * FROM diary_entries ORDER BY dateEpochDay, id")
    suspend fun getAll(): List<DiaryEntryWithGarments>

    /** Only for refilling the test user's wardrobe. */
    @Query("DELETE FROM diary_entries")
    suspend fun deleteAll()
}
