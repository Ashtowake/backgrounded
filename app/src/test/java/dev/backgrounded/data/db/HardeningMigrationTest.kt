package dev.backgrounded.data.db

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File

@RunWith(RobolectricTestRunner::class)
class HardeningMigrationTest {
    @Test fun `version twelve cold opens through all current migrations with strict validation`() =
        runBlocking {
            val context = RuntimeEnvironment.getApplication()
            val name = "migration-hardening.db"
            context.deleteDatabase(name)
            val schema =
                Json.parseToJsonElement(
                    File("schemas/dev.backgrounded.data.db.BackgroundedDatabase/12.json")
                        .readText(),
                ).jsonObject.getValue("database").jsonObject
            SQLiteDatabase.openOrCreateDatabase(
                context.getDatabasePath(name).apply { parentFile?.mkdirs() },
                null,
            ).use {
                    old ->
                schema.getValue("entities").jsonArray.forEach { entity ->
                    val data = entity.jsonObject
                    val table = data.getValue("tableName").jsonPrimitive.content
                    old.execSQL(data.getValue("createSql").jsonPrimitive.content.replace("${'$'}{TABLE_NAME}", table))
                    data["indices"]?.jsonArray?.forEach { index ->
                        old.execSQL(
                            index.jsonObject.getValue("createSql").jsonPrimitive.content
                                .replace("${'$'}{TABLE_NAME}", table),
                        )
                    }
                }
                schema.getValue("setupQueries").jsonArray.forEach { old.execSQL(it.jsonPrimitive.content) }
                insertLegacy(old, "albums", mapOf("id" to 1L, "name" to "Keep", "slideSpeedPxPerSecond" to 54f))
                insertLegacy(old, "backgrounds", mapOf("id" to 1L, "albumId" to 1L))
                insertLegacy(
                    old,
                    "background_framings",
                    mapOf(
                        "backgroundId" to 1L,
                        "displayTarget" to "COVER",
                        "surface" to "HOME",
                        "scrollStartFraction" to 1f,
                        "scrollSpanFraction" to 0.1f,
                    ),
                )
                old.version = 12
            }
            val db =
                Room.databaseBuilder(context, BackgroundedDatabase::class.java, name)
                    .addMigrations(BackgroundedDatabase.MIGRATION_12_13, BackgroundedDatabase.MIGRATION_13_14).build()
            try {
                db.openHelper.readableDatabase.query(
                    "SELECT slideSecondsPerScreen, slideAdvanceOnEnd FROM albums",
                ).use {
                    it.moveToFirst()
                    assertEquals(20f, it.getFloat(0), 0f)
                    assertEquals(0, it.getInt(1))
                }
                db.openHelper.readableDatabase.query(
                    "SELECT slideStartFraction, slideEndFraction FROM background_framings",
                ).use {
                    it.moveToFirst()
                    assertEquals(0.95f, it.getFloat(0), 0.00001f)
                    assertEquals(1f, it.getFloat(1), 0f)
                }
                assertEquals(0, db.historyDao().count())
                assertEquals(0, db.hardeningDao().pendingOperations())
                db.hardeningDao().recordDocument(ScanDocumentEntity(1, "document", 10, 20, "DUPLICATE"))
                assertEquals("DUPLICATE", db.hardeningDao().document(1, "document")?.status)
            } finally {
                db.close()
                context.deleteDatabase(name)
            }
        }

    @Suppress("NestedBlockDepth") // Populate required columns of the exported legacy schema.
    private fun insertLegacy(db: SQLiteDatabase, table: String, overrides: Map<String, Any>) {
        val values = ContentValues()
        db.rawQuery("PRAGMA table_info($table)", null).use { columns ->
            while (columns.moveToNext()) {
                val column = columns.getString(1)
                val value = overrides[column]
                when (value) {
                    is String -> values.put(column, value)
                    is Long -> values.put(column, value)
                    is Float -> values.put(column, value)
                    else ->
                        if (columns.getInt(3) != 0 && columns.isNull(4)) {
                            when (columns.getString(2)) {
                                "TEXT" -> values.put(column, "")
                                "REAL" -> values.put(column, 0f)
                                else -> values.put(column, 0L)
                            }
                        }
                }
            }
        }
        db.insertOrThrow(table, null, values)
    }
}
