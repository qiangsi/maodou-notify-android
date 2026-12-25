package com.maodou.notify.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlinx.coroutines.runBlocking
import java.io.File

/**
 * v1.7.32：Room 迁移回归测试（P0-6）。
 * 从手工构造的 v1/v2 库出发，验证 MIGRATION_1_2、MIGRATION_2_3 不丢数据且新表/新列齐全。
 * 需在有 Android 运行环境时执行（./gradlew connectedAndroidTest）。
 */
@RunWith(AndroidJUnit4::class)
class AppDatabaseMigrationTest {

    private val v1CreateSql = """
        CREATE TABLE notifications (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            packageName TEXT NOT NULL,
            appName TEXT NOT NULL,
            titleEnc TEXT NOT NULL,
            textEnc TEXT NOT NULL,
            timestamp INTEGER NOT NULL,
            channel TEXT,
            result TEXT NOT NULL,
            filterReason TEXT,
            score INTEGER NOT NULL,
            marked INTEGER,
            removedReason TEXT,
            bigTextEnc TEXT
        )
    """.trimIndent()

    private fun createLegacyDb(ctx: Context, name: String, version: Int) {
        ctx.deleteDatabase(name)
        val path = File(ctx.filesDir.parentFile, "databases/$name")
        path.parentFile?.mkdirs()
        val db = android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(path, null)
        db.execSQL(v1CreateSql)
        db.execSQL("CREATE INDEX index_notifications_timestamp ON notifications(timestamp)")
        db.execSQL("CREATE INDEX index_notifications_packageName ON notifications(packageName)")
        db.execSQL("INSERT INTO notifications (packageName, appName, titleEnc, textEnc, timestamp, result, score) VALUES ('com.demo', 'Demo', 'enc', 'enc', 1000, 'kept', 0)")
        db.execSQL("CREATE TABLE rules (id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, enabled INTEGER NOT NULL, packageNames TEXT NOT NULL, keywordInclude TEXT NOT NULL, keywordExclude TEXT NOT NULL, timeStartMin INTEGER NOT NULL, timeEndMin INTEGER NOT NULL, daysOfWeek TEXT NOT NULL, chargingOnly INTEGER NOT NULL, screenOffOnly INTEGER NOT NULL, action TEXT NOT NULL, actionParam TEXT NOT NULL, priority INTEGER NOT NULL, createdAt INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE ai_feedback (id INTEGER PRIMARY KEY AUTOINCREMENT, packageName TEXT NOT NULL, textEnc TEXT NOT NULL, label INTEGER NOT NULL, timestamp INTEGER NOT NULL)")
        db.execSQL("PRAGMA user_version = $version")
        db.close()
    }

    @Test
    fun migrateV1ToV3KeepsHistory() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val name = "migration_v1_to_v3.db"
        createLegacyDb(ctx, name, 1)
        val db = Room.databaseBuilder(ctx, AppDatabase::class.java, name)
            .addMigrations(AppDatabase.MIGRATION_1_2, AppDatabase.MIGRATION_2_3)
            .build()
        try {
            val count = runBlocking { db.notificationDao().countAll() }
            assertEquals(1, count)
            val cols = db.query("PRAGMA table_info(notifications)", null)
            cols.use { c ->
                val names = mutableSetOf<String>()
                while (c.moveToNext()) names.add(c.getString(c.getColumnIndexOrThrow("name")))
                assertTrue(names.contains("sysKey"))
                assertTrue(names.contains("category"))
            }
            val tables = db.query("SELECT name FROM sqlite_master WHERE type='table'", null)
            tables.use { c ->
                val names = mutableSetOf<String>()
                while (c.moveToNext()) names.add(c.getString(0))
                assertTrue(names.contains("achievement_defs"))
                assertTrue(names.contains("achievement_events"))
                assertTrue(names.contains("achievement_reward_claims"))
            }
        } finally {
            db.close()
            ctx.deleteDatabase(name)
        }
    }
}
