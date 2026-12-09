package de.todonc.data.local.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import de.todonc.data.local.entity.MyDayEntryEntity
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate

@Dao
interface MyDayDao {
    @Query("SELECT * FROM my_day_entries WHERE localDate = :date ORDER BY taskUid")
    fun observeForDate(date: LocalDate): Flow<List<MyDayEntryEntity>>

    @Query("SELECT * FROM my_day_entries WHERE localDate = :date ORDER BY taskUid")
    suspend fun getForDate(date: LocalDate): List<MyDayEntryEntity>

    @Query("SELECT EXISTS(SELECT 1 FROM my_day_entries WHERE taskUid = :taskUid AND localDate = :date)")
    suspend fun contains(taskUid: String, date: LocalDate): Boolean

    @Query("SELECT * FROM my_day_entries ORDER BY localDate, taskUid")
    suspend fun getAll(): List<MyDayEntryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: MyDayEntryEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entities: List<MyDayEntryEntity>)

    @Delete
    suspend fun delete(entity: MyDayEntryEntity)

    @Query("DELETE FROM my_day_entries WHERE taskUid = :taskUid AND localDate = :date")
    suspend fun delete(taskUid: String, date: LocalDate)

    @Query("DELETE FROM my_day_entries")
    suspend fun deleteAll()

    @Transaction
    suspend fun replaceAll(entities: List<MyDayEntryEntity>) {
        deleteAll()
        if (entities.isNotEmpty()) insertAll(entities)
    }
}
