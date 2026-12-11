package com.custom.teldrive.nativeapp.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters

class Converters {
    @TypeConverter
    fun authStateToString(value: AuthState): String = value.name

    @TypeConverter
    fun stringToAuthState(value: String): AuthState =
        runCatching { AuthState.valueOf(value) }.getOrDefault(AuthState.DRAFT_CONFIG)

    @TypeConverter
    fun taskStatusToString(value: TaskStatus): String = value.name

    @TypeConverter
    fun stringToTaskStatus(value: String): TaskStatus =
        runCatching { TaskStatus.valueOf(value) }.getOrDefault(TaskStatus.QUEUED)
}

/**
 * Android-local state ONLY (workspace profiles, aria2 tasks, bot pool, backup
 * rules). This is NOT the Neon PostgreSQL database — never confuse the two.
 */
@Database(
    entities = [
        WorkspaceProfileEntity::class,
        Aria2TaskEntity::class,
        BotEntity::class,
        BackupRuleEntity::class
    ],
    version = 1,
    exportSchema = true
)
@TypeConverters(Converters::class)
abstract class TeldriveDb : RoomDatabase() {
    abstract fun workspaceProfileDao(): WorkspaceProfileDao
    abstract fun aria2TaskDao(): Aria2TaskDao
    abstract fun botDao(): BotDao
    abstract fun backupRuleDao(): BackupRuleDao

    companion object {
        const val NAME = "teldrive-native.db"
    }
}
