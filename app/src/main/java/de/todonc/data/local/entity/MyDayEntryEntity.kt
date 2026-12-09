package de.todonc.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import java.time.LocalDate

@Entity(
    tableName = "my_day_entries",
    primaryKeys = ["taskUid", "localDate"],
    foreignKeys = [
        ForeignKey(
            entity = TaskEntity::class,
            parentColumns = ["uid"],
            childColumns = ["taskUid"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("taskUid")],
)
data class MyDayEntryEntity(
    val taskUid: String,
    val localDate: LocalDate,
)
