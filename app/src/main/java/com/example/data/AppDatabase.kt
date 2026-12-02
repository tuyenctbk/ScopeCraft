package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

@Database(entities = [JobWalkthrough::class], version = 1, exportSchema = false)
@TypeConverters(JobWalkthroughConverters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun jobWalkthroughDao(): JobWalkthroughDao

    companion object {
        private const val DATABASE_NAME = "job_walkthrough_app.db"

        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getDatabase(context: Context): AppDatabase = getInstance(context)

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    DATABASE_NAME
                )
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
