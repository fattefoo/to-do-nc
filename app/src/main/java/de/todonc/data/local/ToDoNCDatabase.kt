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
    version = 6,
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
        val ACCOUNT_MIGRATIONS get() = arrayOf(
            MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6,
        )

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

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tasks ADD COLUMN deletedAt TEXT")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_tasks_deletedAt ON tasks(deletedAt)")
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE task_lists ADD COLUMN deletedAt TEXT")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_task_lists_deletedAt ON task_lists(deletedAt)")
            }
        }
    }
}
