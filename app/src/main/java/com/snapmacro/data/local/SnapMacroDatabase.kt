package com.snapmacro.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters

class SnapMacroConverters {
    @TypeConverter
    fun fromSyncStatus(status: SyncStatus): String = status.name

    @TypeConverter
    fun toSyncStatus(raw: String): SyncStatus =
        runCatching { SyncStatus.valueOf(raw) }.getOrDefault(SyncStatus.QUEUED)
}

@Database(
    entities = [MealLogEntity::class],
    version = 1,
    exportSchema = false,
)
@TypeConverters(SnapMacroConverters::class)
abstract class SnapMacroDatabase : RoomDatabase() {
    abstract fun mealLogDao(): MealLogDao

    companion object {
        @Volatile
        private var instance: SnapMacroDatabase? = null

        fun getInstance(context: Context): SnapMacroDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    SnapMacroDatabase::class.java,
                    "snapmacro.db",
                ).build().also { instance = it }
            }
        }
    }
}
