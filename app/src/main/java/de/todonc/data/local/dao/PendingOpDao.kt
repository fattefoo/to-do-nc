package de.todonc.data.local.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import de.todonc.data.local.entity.PendingOpEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface PendingOpDao {
    @Query("SELECT * FROM pending_ops ORDER BY createdAt, id")
    fun observeAll(): Flow<List<PendingOpEntity>>

    @Query("SELECT * FROM pending_ops ORDER BY createdAt, id")
    suspend fun getAll(): List<PendingOpEntity>

    @Query("SELECT * FROM pending_ops WHERE id = :id")
    suspend fun getById(id: String): PendingOpEntity?

    @Query("DELETE FROM pending_ops WHERE listId = :listId")
    suspend fun deleteByList(listId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: PendingOpEntity)

    @Update
    suspend fun update(entity: PendingOpEntity)

    @Delete
    suspend fun delete(entity: PendingOpEntity)
}
