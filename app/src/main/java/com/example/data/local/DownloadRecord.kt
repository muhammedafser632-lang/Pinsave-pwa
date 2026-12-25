package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "download_history",
    indices = [Index(value = ["mediaUrl"]), Index(value = ["downloadedAtMillis"])],
)
data class DownloadRecord(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sourceUrl: String,
    val mediaUrl: String,
    val fileName: String,
    val title: String,
    val mediaType: String, // "IMAGE" or "VIDEO"
    val mimeType: String,
    val qualityLabel: String,
    val fileSizeBytes: Long,
    val contentUri: String,
    val downloadedAtMillis: Long = System.currentTimeMillis(),
)
