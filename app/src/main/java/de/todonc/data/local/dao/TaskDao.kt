package de.todonc.data.local.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Query
import androidx.room.Embedded
import androidx.room.Upsert
import androidx.room.Update
import de.todonc.data.local.entity.TaskEntity
import kotlinx.coroutines.flow.Flow

data class TaskSearchRow(
    @Embedded val task: TaskEntity,
    val listName: String,
)

@Dao
interface TaskDao {
    @Query("SELECT * FROM tasks WHERE deletedAt IS NULL AND dueDate IS NOT NULL AND status NOT IN ('COMPLETED', 'CANCELLED') ORDER BY dueDate, sortOrder, uid")
    fun observePlanned(): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks WHERE deletedAt IS NULL AND status = 'COMPLETED' ORDER BY sortOrder, uid")
    fun observeCompleted(): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks WHERE deletedAt IS NULL AND listId = :listId ORDER BY sortOrder, uid")
    fun observeByList(listId: String): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks WHERE deletedAt IS NULL ORDER BY sortOrder, dueDate, title COLLATE NOCASE, uid")
    fun observeAllTasks(): Flow<List<TaskEntity>>

    @Query("""
        SELECT tasks.*, task_lists.name AS listName
        FROM tasks INNER JOIN task_lists ON tasks.listId = task_lists.listId
        WHERE tasks.deletedAt IS NULL
          AND tasks.status != 'CANCELLED'
          AND (tasks.title LIKE '%' || :query || '%' OR COALESCE(tasks.notes, '') LIKE '%' || :query || '%')
        ORDER BY CASE WHEN tasks.status = 'COMPLETED' THEN 1 ELSE 0 END,
                 CASE WHEN tasks.dueDate IS NULL THEN 1 ELSE 0 END,
                 tasks.dueDate, tasks.dueDateTime, tasks.sortOrder, tasks.title COLLATE NOCASE
    """)
    fun search(query: String): Flow<List<TaskSearchRow>>

    @Query("SELECT * FROM tasks WHERE deletedAt IS NULL AND parentTaskId = :parentTaskId ORDER BY sortOrder, uid")
    fun observeChildren(parentTaskId: String): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks WHERE deletedAt IS NULL AND uid = :uid")
    suspend fun getById(uid: String): TaskEntity?

    @Query("SELECT * FROM tasks WHERE uid = :uid")
    suspend fun getByIdIncludingTrash(uid: String): TaskEntity?

    @Query("SELECT * FROM tasks WHERE deletedAt IS NULL")
    suspend fun getAll(): List<TaskEntity>

    @Query("SELECT * FROM tasks")
    suspend fun getAllIncludingTrash(): List<TaskEntity>

    @Query("SELECT * FROM tasks WHERE deletedAt IS NOT NULL ORDER BY deletedAt DESC, title COLLATE NOCASE")
    fun observeTrash(): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks WHERE deletedAt IS NOT NULL ORDER BY deletedAt DESC, title COLLATE NOCASE")
    suspend fun getAllInTrash(): List<TaskEntity>

    @Query("SELECT * FROM tasks WHERE deletedAt IS NULL AND href = :href LIMIT 1")
    suspend fun getByHref(href: String): TaskEntity?

    @Upsert
    suspend fun insert(entity: TaskEntity)

    @Upsert
    suspend fun insertAll(entities: List<TaskEntity>)

    @Update
    suspend fun update(entity: TaskEntity)

    @Delete
    suspend fun delete(entity: TaskEntity)

    @Query("DELETE FROM tasks WHERE uid = :uid")
    suspend fun deleteById(uid: String)

    @Query("DELETE FROM tasks WHERE uid = :uid AND deletedAt IS NULL")
    suspend fun deleteByIdIfNotTrashed(uid: String)

    @Query("DELETE FROM tasks WHERE listId = :listId")
    suspend fun deleteByList(listId: String)

    @Query("DELETE FROM tasks WHERE deletedAt IS NULL AND listId = :listId AND uid NOT IN (:retainedUids)")
    suspend fun deleteMissingFromList(listId: String, retainedUids: List<String>)

    @Query("UPDATE tasks SET deletedAt = :deletedAt WHERE uid = :uid")
    suspend fun markDeleted(uid: String, deletedAt: java.time.Instant)

    @Query("UPDATE tasks SET deletedAt = :deletedAt WHERE listId = :listId")
    suspend fun markListDeleted(listId: String, deletedAt: java.time.Instant)

    @Query("UPDATE tasks SET deletedAt = NULL WHERE uid = :uid")
    suspend fun markRestored(uid: String)

    @Query("DELETE FROM tasks WHERE deletedAt IS NOT NULL AND deletedAt <= :cutoff")
    suspend fun deleteTrashBefore(cutoff: java.time.Instant)
}
