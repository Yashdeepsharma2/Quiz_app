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
    version = 7,
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun appDao(): AppDao

    companion object {
        private val instances = mutableMapOf<String, AppDatabase>()

        val MIGRATION_5_6 = object : androidx.room.migration.Migration(5, 6) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                for (column in listOf("pausedAt", "totalPausedMs", "lastSavedAt")) {
                    db.execSQL("ALTER TABLE test_attempts ADD COLUMN $column INTEGER NOT NULL DEFAULT 0")
                }
                db.execSQL("ALTER TABLE tests ADD COLUMN paid INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE tests ADD COLUMN demo INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE tests ADD COLUMN price REAL NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE questions ADD COLUMN sortPosition INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_6_7 = object : androidx.room.migration.Migration(6, 7) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                for (column in listOf("imageUrl", "optionAImageUrl", "optionBImageUrl", "optionCImageUrl", "optionDImageUrl")) {
                    db.execSQL("ALTER TABLE questions ADD COLUMN $column TEXT NOT NULL DEFAULT ''")
                }
            }
        }

        // Keep the original DB for the durable, UID-filtered attempt queue.
        // Disposable course caches are isolated by account, including after logout.
        @Synchronized
        fun getDatabase(context: Context, uid: String? = null): AppDatabase {
            val name = if (uid == null) "quizx_offline_db" else
                "quizx_cache_${java.util.UUID.nameUUIDFromBytes(uid.toByteArray())}"
            return instances.getOrPut(name) {
                Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, name)
                    .addMigrations(MIGRATION_5_6, MIGRATION_6_7)
                    .build()
            }
        }
    }
}
