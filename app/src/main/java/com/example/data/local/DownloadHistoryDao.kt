package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface DownloadHistoryDao {

  @Query("SELECT * FROM download_history ORDER BY downloadedAtMillis DESC")
  fun observeAll(): Flow<List<DownloadRecord>>

  @Query("SELECT * FROM download_history WHERE mediaType = :mediaType ORDER BY downloadedAtMillis DESC")
  fun observeByType(mediaType: String): Flow<List<DownloadRecord>>

  @Query("SELECT * FROM download_history WHERE mediaUrl = :mediaUrl LIMIT 1")
  suspend fun findByMediaUrl(mediaUrl: String): DownloadRecord?

  @Query("SELECT * FROM download_history WHERE sourceUrl = :sourceUrl LIMIT 1")
  suspend fun findBySourceUrl(sourceUrl: String): DownloadRecord?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insert(record: DownloadRecord): Long

  @Query("DELETE FROM download_history WHERE id = :id")
  suspend fun deleteById(id: Long)

  @Query("DELETE FROM download_history")
  suspend fun deleteAll()
}
