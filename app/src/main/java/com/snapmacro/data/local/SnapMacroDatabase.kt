package com.snapmacro.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

class SnapMacroConverters {
    @TypeConverter
    fun fromSyncStatus(status: SyncStatus): String = status.name

    @TypeConverter
    fun toSyncStatus(raw: String): SyncStatus =
        runCatching { SyncStatus.valueOf(raw) }.getOrDefault(SyncStatus.QUEUED)
}

@Database(
    entities = [MealLogEntity::class, FavoriteMealEntity::class],
    version = 2,
    exportSchema = false,
)
@TypeConverters(SnapMacroConverters::class)
abstract class SnapMacroDatabase : RoomDatabase() {
    abstract fun mealLogDao(): MealLogDao
    abstract fun favoriteMealDao(): FavoriteMealDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `favorite_meals` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `mealName` TEXT NOT NULL,
                        `mealSlot` TEXT NOT NULL,
                        `calories` INTEGER NOT NULL,
                        `proteinG` REAL NOT NULL,
                        `carbsG` REAL NOT NULL,
                        `fatG` REAL NOT NULL,
                        `notes` TEXT NOT NULL,
                        `useCount` INTEGER NOT NULL,
                        `lastUsedAtEpochMs` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_favorite_meals_mealName` ON `favorite_meals` (`mealName`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_favorite_meals_lastUsedAtEpochMs` ON `favorite_meals` (`lastUsedAtEpochMs`)")
            }
        }

        @Volatile
        private var instance: SnapMacroDatabase? = null

        fun getInstance(context: Context): SnapMacroDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    SnapMacroDatabase::class.java,
                    "snapmacro.db",
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { instance = it }
            }
        }
    }
}
