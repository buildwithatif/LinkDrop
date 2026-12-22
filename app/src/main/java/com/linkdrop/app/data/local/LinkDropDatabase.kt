package com.linkdrop.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [DownloadEntity::class],
    version = 1,
    exportSchema = false
)
abstract class LinkDropDatabase : RoomDatabase() {
    abstract fun downloadDao(): DownloadDao

    companion object {
        @Volatile
        private var instance: LinkDropDatabase? = null

        fun getInstance(context: Context): LinkDropDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    LinkDropDatabase::class.java,
                    "linkdrop.db"
                ).fallbackToDestructiveMigration().build().also { instance = it }
            }
        }
    }
}
