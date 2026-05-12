package com.studypur.quizx.offline.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        BatchEntity::class,
        TestEntity::class,
        QuestionEntity::class,
        TestAttemptEntity::class,
        SubjectEntity::class,
        ChapterEntity::class,
        ContentEntity::class
    ],
    version = 5,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun appDao(): AppDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "quizx_offline_db"
                )
                    // QuestionEntity dropped its `correctAnswer` column to keep
                    // answer keys off-device. The cache only holds question text +
                    // options; scoring happens server-side. App is unreleased, so
                    // a destructive migration is acceptable here.
                    .fallbackToDestructiveMigration()
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
