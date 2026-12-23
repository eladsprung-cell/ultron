package app.ultron.assistant.core.data

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import app.ultron.assistant.testContext
import java.io.File
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Whoever updates from any older version keeps every row. The old files are made from the schemas in the repository. */
@RunWith(RobolectricTestRunner::class)
class UpgradeTest {
    private fun JSONArray.all() = List(length()) { getJSONObject(it) }

    /** One row in every table. Returns the names of the tables. */
    private fun old(version: Int, file: File): Map<String, List<String>> {
        val schema = JSONObject(File("schemas/app.ultron.assistant.core.data.UltronDatabase/$version.json").readText()).getJSONObject("database")
        file.parentFile!!.mkdirs(); file.delete()
        val tables = schema.getJSONArray("entities").all()
        SQLiteDatabase.openOrCreateDatabase(file, null).use { sql ->
            tables.forEach { table ->
                sql.execSQL(table.getString("createSql").replace("\${TABLE_NAME}", table.getString("tableName")))
                table.optJSONArray("indices")?.all()?.forEach { sql.execSQL(it.getString("createSql").replace("\${TABLE_NAME}", table.getString("tableName"))) }
            }
            schema.getJSONArray("setupQueries").let { all -> repeat(all.length()) { sql.execSQL(all.getString(it)) } }
            tables.forEach { table ->
                val row = ContentValues()
                table.getJSONArray("fields").all().forEach { field -> field.getString("columnName").let { if (field.getString("affinity") == "INTEGER") row.put(it, 1) else row.put(it, "שלום $it") } }
                assertTrue(sql.insertOrThrow(table.getString("tableName"), null, row) > 0)
            }
            sql.version = version
        }
        return tables.associate { table -> table.getString("tableName") to table.getJSONArray("fields").all().map { it.getString("columnName") } }
    }

    @Test fun `every older version keeps all its data`() = runBlocking {
        val newest = File("schemas/app.ultron.assistant.core.data.UltronDatabase").list()!!.maxOf { it.removeSuffix(".json").toInt() }
        (1..newest).forEach { version ->
            val file = testContext().getDatabasePath("upgrade$version.db")
            val tables = old(version, file)
            val database = Room.databaseBuilder<UltronDatabase>(testContext(), file.name).setDriver(AndroidSQLiteDriver()).build()
            assertEquals("version $version", "שלום text", database.memories().everyone().single().text)
            // What was saved before there were people belongs to the owner of the phone.
            if (version < 5) assertEquals("version $version", 1, database.memories().allNow(app.ultron.assistant.core.profile.OWNER).size)
            database.close()
            SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use { sql ->
                assertEquals(newest, sql.version)
                tables.forEach { (table, columns) ->
                    sql.rawQuery("SELECT ${columns.joinToString { "`$it`" }} FROM `$table`", null).use { row ->
                        assertTrue("version $version, $table", row.moveToFirst())
                        columns.forEachIndexed { i, column -> assertTrue("version $version, $table.$column", row.getString(i).let { it == "1" || it == "שלום $column" }) }
                    }
                }
            }
        }
    }
}
