package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
  entities =
    [
      TrackEntity::class,
      PlaylistEntity::class,
      PlaylistTrackCrossRef::class,
      CachedSearchQueryEntity::class,
      SearchCacheTrackCrossRef::class,
      BookEntity::class,
      BookAnnotationEntity::class,
      VideoEntity::class,
    ],
  version = 3,
  exportSchema = false,
)
abstract class MmsDatabase : RoomDatabase() {
  abstract fun mmsDao(): MmsDao

  companion object {
    @Volatile private var instance: MmsDatabase? = null

    fun getInstance(context: Context): MmsDatabase =
      instance
        ?: synchronized(this) {
          instance
            ?: Room.databaseBuilder(
                context.applicationContext,
                MmsDatabase::class.java,
                "mms_entertainment.db",
              )
              .fallbackToDestructiveMigration(dropAllTables = true)
              .build()
              .also { instance = it }
        }
  }
}
