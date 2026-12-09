package de.todonc.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import de.todonc.data.local.dao.AccountDao
import de.todonc.data.local.dao.MyDayDao
import de.todonc.data.local.dao.PendingOpDao
import de.todonc.data.local.dao.ShareDao
import de.todonc.data.local.dao.TaskDao
import de.todonc.data.local.dao.TaskListDao
import de.todonc.data.local.entity.AccountEntity
import de.todonc.data.local.entity.MyDayEntryEntity
import de.todonc.data.local.entity.PendingOpEntity
import de.todonc.data.local.entity.ShareEntity
import de.todonc.data.local.entity.TaskEntity
import de.todonc.data.local.entity.TaskListEntity

@Database(
    entities = [
        AccountEntity::class,
        TaskListEntity::class,
        TaskEntity::class,
        ShareEntity::class,
        MyDayEntryEntity::class,
        PendingOpEntity::class,
    ],
    version = 4,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class ToDoNCDatabase : RoomDatabase() {
    abstract fun accountDao(): AccountDao
    abstract fun taskListDao(): TaskListDao
    abstract fun taskDao(): TaskDao
    abstract fun shareDao(): ShareDao
    abstract fun myDayDao(): MyDayDao
    abstract fun pendingOpDao(): PendingOpDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE task_lists ADD COLUMN isMyDay INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE task_lists ADD COLUMN memberCount INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tasks ADD COLUMN attachmentsJson TEXT NOT NULL DEFAULT '[]'")
            }
        }
    }
}
