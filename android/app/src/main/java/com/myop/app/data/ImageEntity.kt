package com.myop.app.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "images", primaryKeys = ["kind", "key"])
data class ImageEntity(
    val kind: String,
    val key: String,
    val path: String,
)

@Dao
interface ImageDao {
    @Query("SELECT * FROM images")
    fun observe(): Flow<List<ImageEntity>>

    @Query("SELECT * FROM images")
    suspend fun getAll(): List<ImageEntity>

    @Query("SELECT * FROM images WHERE kind = :kind AND `key` = :key")
    suspend fun get(kind: String, key: String): ImageEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(image: ImageEntity)

    @Query("DELETE FROM images WHERE kind = :kind AND `key` = :key")
    suspend fun delete(kind: String, key: String)
}
