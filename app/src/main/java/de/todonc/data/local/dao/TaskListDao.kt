package de.todonc.data.local.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Query
import androidx.room.Upsert
import androidx.room.Update
import de.todonc.data.local.entity.TaskListEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface TaskListDao {
    @Query("SELECT * FROM task_lists WHERE deletedAt IS NULL ORDER BY `order`, name")
    fun observeAll(): Flow<List<TaskListEntity>>

    @Query("SELECT * FROM task_lists ORDER BY `order`, name")
    fun observeAllIncludingTrash(): Flow<List<TaskListEntity>>

    @Query("SELECT * FROM task_lists WHERE listId = :listId AND deletedAt IS NULL")
    suspend fun getById(listId: String): TaskListEntity?

    @Query("SELECT * FROM task_lists WHERE listId = :listId")
    suspend fun getByIdIncludingTrash(listId: String): TaskListEntity?

    @Query("SELECT * FROM task_lists WHERE deletedAt IS NULL")
    suspend fun getAll(): List<TaskListEntity>

    @Query("SELECT * FROM task_lists")
    suspend fun getAllIncludingTrash(): List<TaskListEntity>

    @Query("DELETE FROM task_lists WHERE listId = :listId")
    suspend fun deleteById(listId: String)

    @Upsert
    suspend fun insertAll(entities: List<TaskListEntity>)

    @Query("UPDATE task_lists SET syncToken = :syncToken, ctag = :ctag, lastSyncAt = :lastSyncAt WHERE listId = :listId")
    suspend fun updateSyncState(listId: String, syncToken: String?, ctag: String?, lastSyncAt: java.time.Instant?)

    @Upsert
    suspend fun insert(entity: TaskListEntity)

    @Update
    suspend fun update(entity: TaskListEntity)

    @Delete
    suspend fun delete(entity: TaskListEntity)
}
