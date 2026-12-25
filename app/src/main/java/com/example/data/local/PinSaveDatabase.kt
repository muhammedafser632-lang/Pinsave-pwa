package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(entities = [DownloadRecord::class], version = 1, exportSchema = false)
abstract class PinSaveDatabase : RoomDatabase() {
  abstract fun downloadHistoryDao(): DownloadHistoryDao

  companion object {
    @Volatile private var instance: PinSaveDatabase? = null

    fun getInstance(context: Context): PinSaveDatabase {
      return instance
          ?: synchronized(this) {
            instance
                ?: Room.databaseBuilder(
                        context.applicationContext,
                        PinSaveDatabase::class.java,
                        "pinsave_local.db",
                    )
                    .build()
                    .also { instance = it }
          }
    }
  }
}
