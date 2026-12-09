package de.todonc.data.local.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Query
import androidx.room.Upsert
import androidx.room.Update
import de.todonc.data.local.entity.ShareEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ShareDao {
    @Query("SELECT * FROM shares WHERE listId = :listId ORDER BY displayName")
    fun observeForList(listId: String): Flow<List<ShareEntity>>

    @Upsert
    suspend fun insert(entity: ShareEntity)

    @Query("DELETE FROM shares WHERE listId = :listId AND principalHref = :principalHref")
    suspend fun deleteForPrincipal(listId: String, principalHref: String)

    @Update
    suspend fun update(entity: ShareEntity)

    @Delete
    suspend fun delete(entity: ShareEntity)
}
