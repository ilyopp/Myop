package com.myop.app.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface TrackDao {
    @Query("SELECT * FROM tracks ORDER BY title COLLATE NOCASE ASC")
    fun observeAll(): Flow<List<TrackEntity>>

    @Query("SELECT COUNT(*) FROM tracks WHERE sha256 = :sha256")
    suspend fun countBySha(sha256: String): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(track: TrackEntity): Long

    @Query("SELECT * FROM tracks")
    suspend fun getAll(): List<TrackEntity>

    @Query("SELECT * FROM tracks WHERE sha256 = :sha256")
    suspend fun getBySha(sha256: String): TrackEntity?

    @Query("SELECT * FROM tracks WHERE id = :id")
    suspend fun getById(id: Long): TrackEntity?

    @Update
    suspend fun update(track: TrackEntity)

    @Query("DELETE FROM tracks WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("SELECT * FROM tracks WHERE coverPath IS NULL OR (coverPath != '' AND coverPath NOT LIKE '%_1024.jpg')")
    suspend fun coversToExtract(): List<TrackEntity>

    @Query("UPDATE tracks SET coverPath = :coverPath WHERE id = :id")
    suspend fun setCover(id: Long, coverPath: String)
}
