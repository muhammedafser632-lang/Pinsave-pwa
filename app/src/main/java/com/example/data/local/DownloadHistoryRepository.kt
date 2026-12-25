package com.example.data.local

import kotlinx.coroutines.flow.Flow

class DownloadHistoryRepository(private val dao: DownloadHistoryDao) {
  val allDownloads: Flow<List<DownloadRecord>> = dao.observeAll()

  fun downloadsByType(mediaType: String): Flow<List<DownloadRecord>> =
      dao.observeByType(mediaType)

  suspend fun findDuplicate(mediaUrl: String, sourceUrl: String): DownloadRecord? {
    return dao.findByMediaUrl(mediaUrl) ?: dao.findBySourceUrl(sourceUrl)
  }

  suspend fun recordDownload(record: DownloadRecord): Long = dao.insert(record)

  suspend fun deleteById(id: Long) = dao.deleteById(id)

  suspend fun clearAll() = dao.deleteAll()
}
