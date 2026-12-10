package de.todonc.data.local

import android.content.Context
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ToDoNCDatabaseMigrationTest {
    @Test
    fun versionFourDatabaseAddsNullableDeletedAtColumn() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(null)
                .callback(object : SupportSQLiteOpenHelper.Callback(4) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.execSQL("CREATE TABLE tasks (uid TEXT NOT NULL PRIMARY KEY)")
                        db.execSQL("INSERT INTO tasks (uid) VALUES ('task')")
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build(),
        )
        try {
            val database = helper.writableDatabase
            ToDoNCDatabase.MIGRATION_4_5.migrate(database)
            database.query("SELECT deletedAt FROM tasks WHERE uid = 'task'").use { cursor ->
                check(cursor.moveToFirst())
                assertEquals(null, cursor.getString(0))
            }
        } finally {
            helper.close()
        }
    }

    @Test
    fun versionFiveDatabaseAddsListDeletedAtIndexAndPreservesRows() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(null)
                .callback(object : SupportSQLiteOpenHelper.Callback(5) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.execSQL("CREATE TABLE task_lists (listId TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL)")
                        db.execSQL("INSERT INTO task_lists (listId, name) VALUES ('kept-list', 'Preserved')")
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build(),
        )
        try {
            val database = helper.writableDatabase
            ToDoNCDatabase.MIGRATION_5_6.migrate(database)
            database.query("SELECT name, deletedAt FROM task_lists WHERE listId = 'kept-list'").use { cursor ->
                check(cursor.moveToFirst())
                assertEquals("Preserved", cursor.getString(0))
                assertEquals(null, cursor.getString(1))
            }
            database.query("PRAGMA index_list(task_lists)").use { cursor ->
                var foundIndex = false
                while (cursor.moveToNext()) foundIndex = foundIndex || cursor.getString(1) == "index_task_lists_deletedAt"
                assertEquals(true, foundIndex)
            }
        } finally {
            helper.close()
        }
    }

    @Test
    fun versionThreeDatabaseMigratesAttachmentsWithEmptyListDefault() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(null)
                .callback(object : SupportSQLiteOpenHelper.Callback(3) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.execSQL("CREATE TABLE tasks (uid TEXT NOT NULL PRIMARY KEY)")
                        db.execSQL("INSERT INTO tasks (uid) VALUES ('task')")
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build(),
        )
        try {
            val database = helper.writableDatabase
            ToDoNCDatabase.MIGRATION_3_4.migrate(database)
            database.query("SELECT attachmentsJson FROM tasks WHERE uid = 'task'").use { cursor ->
                check(cursor.moveToFirst())
                assertEquals("[]", cursor.getString(0))
            }
        } finally {
            helper.close()
        }
    }

    @Test
    fun versionTwoDatabaseMigratesMemberCountWithZeroDefault() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(null)
                .callback(object : SupportSQLiteOpenHelper.Callback(2) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.execSQL(
                            """CREATE TABLE task_lists (
                                listId TEXT NOT NULL PRIMARY KEY, href TEXT NOT NULL, name TEXT NOT NULL,
                                color TEXT NOT NULL, `order` INTEGER NOT NULL, parentListId TEXT,
                                ownerPrincipal TEXT, ownerName TEXT, readOnly INTEGER NOT NULL,
                                shared INTEGER NOT NULL, ctag TEXT, syncToken TEXT, lastSyncAt TEXT,
                                isMyDay INTEGER NOT NULL DEFAULT 0
                            )""",
                        )
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build(),
        )
        try {
            val database = helper.writableDatabase
            database.execSQL(
                """INSERT INTO task_lists (
                    listId, href, name, color, `order`, parentListId, ownerPrincipal, ownerName,
                    readOnly, shared, ctag, syncToken, lastSyncAt, isMyDay
                ) VALUES ('list', '/list/', 'List', '#3366FF', 0, NULL, NULL, NULL, 0, 0, NULL, NULL, NULL, 0)""",
            )
            ToDoNCDatabase.MIGRATION_2_3.migrate(database)
            database.query("SELECT memberCount FROM task_lists WHERE listId = 'list'").use { cursor ->
                check(cursor.moveToFirst())
                assertEquals(0, cursor.getInt(0))
            }
        } finally {
            helper.close()
        }
    }
}
