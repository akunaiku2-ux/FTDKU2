package com.custom.teldrive.nativeapp.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface WorkspaceProfileDao {
    @Query("SELECT * FROM workspace_profiles ORDER BY lastUsedAtMs DESC")
    fun observeAll(): Flow<List<WorkspaceProfileEntity>>

    @Query("SELECT * FROM workspace_profiles ORDER BY lastUsedAtMs DESC")
    suspend fun listAll(): List<WorkspaceProfileEntity>

    @Query("SELECT * FROM workspace_profiles WHERE profileId = :profileId")
    suspend fun byId(profileId: String): WorkspaceProfileEntity?

    @Query("SELECT * FROM workspace_profiles WHERE profileId = :profileId")
    fun observeById(profileId: String): Flow<WorkspaceProfileEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(profile: WorkspaceProfileEntity)

    @Update
    suspend fun update(profile: WorkspaceProfileEntity)

    @Query("UPDATE workspace_profiles SET lastUsedAtMs = :now WHERE profileId = :profileId")
    suspend fun touch(profileId: String, now: Long = System.currentTimeMillis())

    @Query("DELETE FROM workspace_profiles WHERE profileId = :profileId")
    suspend fun delete(profileId: String)
}

@Dao
interface Aria2TaskDao {
    @Query("SELECT * FROM aria2_tasks ORDER BY createdAtMs DESC")
    fun observeAll(): Flow<List<Aria2TaskEntity>>

    @Query("SELECT * FROM aria2_tasks WHERE status IN (:statuses)")
    suspend fun byStatus(vararg statuses: TaskStatus): List<Aria2TaskEntity>

    @Query("SELECT * FROM aria2_tasks WHERE taskId = :taskId")
    suspend fun byId(taskId: String): Aria2TaskEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(task: Aria2TaskEntity)

    @Query("UPDATE aria2_tasks SET status = :status, completedBytes = :completed, updatedAtMs = :now WHERE taskId = :taskId")
    suspend fun updateProgress(taskId: String, status: TaskStatus, completed: Long, now: Long = System.currentTimeMillis())

    @Query("DELETE FROM aria2_tasks WHERE taskId = :taskId")
    suspend fun delete(taskId: String)

    @Query("SELECT * FROM aria2_tasks WHERE status NOT IN ('COMPLETED','CANCELLED')")
    suspend fun activeTasks(): List<Aria2TaskEntity>
}

@Dao
interface BotDao {
    @Query("SELECT * FROM bots WHERE profileId = :profileId ORDER BY position")
    fun observeForProfile(profileId: String): Flow<List<BotEntity>>

    @Query("SELECT * FROM bots WHERE profileId = :profileId ORDER BY position")
    suspend fun listForProfile(profileId: String): List<BotEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(bot: BotEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(bots: List<BotEntity>)

    @Query("DELETE FROM bots WHERE botId = :botId")
    suspend fun delete(botId: String)
}

@Dao
interface BackupRuleDao {
    @Query("SELECT * FROM backup_rules WHERE enabled = 1")
    suspend fun enabledRules(): List<BackupRuleEntity>

    @Query("SELECT * FROM backup_rules")
    fun observeAll(): Flow<List<BackupRuleEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(rule: BackupRuleEntity)

    @Query("UPDATE backup_rules SET lastRunAtMs = :now WHERE ruleId = :ruleId")
    suspend fun markRan(ruleId: String, now: Long = System.currentTimeMillis())
}
