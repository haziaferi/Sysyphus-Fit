package com.hazia.sisyphusfit.data

import androidx.room.PooledConnection
import androidx.room.deferredTransaction
import androidx.room.useReaderConnection
import androidx.room.useWriterConnection
import androidx.room.immediateTransaction
import androidx.sqlite.SQLiteException
import androidx.sqlite.SQLiteStatement
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull

/*
 * The one-file backup (harvest row KA9, SPEC:R36): every table in [TABLES], every column, rows by id.
 * It is generic on purpose: it reads the columns from the database itself (PRAGMA table_info), so a
 * column added by a later schema is in the next backup without anyone remembering to add it.
 */

const val BACKUP_FORMAT = "sisyphusfit-backup"
/**
 * 3 since schema 3 (three more tables, five more columns); 2 was schema 2's. A version-1 or version-2 file still restores
 * (SPEC:R36, SPEC:R121).
 */
const val BACKUP_VERSION = 3

class BackupException(message: String, cause: Throwable? = null) : Exception(message, cause)

private val json = Json { prettyPrint = true }

/**
 * Every row of every table as JSON text. Two exports of the same data are byte-identical. The tables are read in one
 * transaction, so a write landing between two of them cannot leave a set whose session is not in the file.
 */
suspend fun exportBackup(db: SisyphusDatabase): String = db.useReaderConnection { c ->
    val tables = linkedMapOf<String, JsonElement>()
    c.deferredTransaction {
        for (table in TABLES) {
            val cols = columns(this, table)
            val rows = usePrepared("SELECT ${cols.joinToString { "`${it.name}`" }} FROM `$table` ORDER BY id") { s ->
                buildList { while (s.step()) add(JsonObject(cols.mapIndexed { i, col -> col.name to read(s, i, col) }.toMap())) }
            }
            tables[table] = JsonArray(rows)
        }
    }
    json.encodeToString(
        JsonElement.serializer(),
        JsonObject(
            linkedMapOf(
                "format" to JsonPrimitive(BACKUP_FORMAT),
                "version" to JsonPrimitive(BACKUP_VERSION),
                "schema" to JsonPrimitive(SCHEMA_VERSION),
                "tables" to JsonObject(tables),
            ),
        ),
    )
}

/**
 * Replaces everything with [text] in one transaction: on any refusal or failure nothing changes.
 * Refuses another format, a newer backup or schema, an unknown table and a column this database
 * does not have; a table or column the backup lacks is left empty or at its default, except that a set without a type
 * (every set of a backup older than version 3) takes its exercise's type (SPEC:R121), as the migration gives it.
 */
suspend fun restoreBackup(db: SisyphusDatabase, text: String) {
    val root = try {
        json.parseToJsonElement(text)
    } catch (_: SerializationException) {
        throw BackupException("not a backup file")
    } as? JsonObject ?: throw BackupException("not a backup file")
    if ((root["format"] as? JsonPrimitive)?.content != BACKUP_FORMAT) throw BackupException("not a SisyphusFit backup")
    val version = root.whole("version")
    if (version > BACKUP_VERSION) throw BackupException("backup version $version is newer than this app")
    val schema = root.whole("schema")
    if (schema > SCHEMA_VERSION) throw BackupException("backup schema $schema is newer than this app")
    val tables = root["tables"] as? JsonObject ?: throw BackupException("no tables")
    tables.keys.firstOrNull { it !in TABLES }?.let { throw BackupException("unknown table $it") }
    // Every shape is checked before anything is deleted, so a malformed file is refused as one.
    val rows = tables.mapValues { (table, list) ->
        val array = list as? JsonArray ?: throw BackupException("$table is not a list of rows")
        array.map { it as? JsonObject ?: throw BackupException("$table has a row that is not an object") }
    }

    try {
        db.useWriterConnection<Unit> { t ->
            t.immediateTransaction {
                for (table in TABLES.reversed()) exec(this, "DELETE FROM `$table`")
                for (table in TABLES) {
                    val cols = columns(this, table).associateBy { it.name }
                    for (obj in rows[table].orEmpty()) {
                        obj.keys.firstOrNull { it !in cols }?.let { throw BackupException("$table has no column $it") }
                        val names = obj.keys.toList()
                        val sql = "INSERT INTO `$table` (${names.joinToString { "`$it`" }}) VALUES (${names.joinToString { "?" }})"
                        usePrepared(sql) { s ->
                            names.forEachIndexed { i, n -> bind(s, i + 1, cols.getValue(n), obj.getValue(n)) }
                            s.step()
                        }
                    }
                }
                exec(this, FILL_SET_KINDS)
            }
        }
    } catch (e: SQLiteException) {
        // A missing required column, a repeated id or a set whose session is not in the file: the rows do not fit.
        throw BackupException("the backup's rows do not fit together: ${e.message}", e)
    }
}

private fun JsonObject.whole(key: String): Int =
    (this[key] as? JsonPrimitive)?.intOrNull ?: throw BackupException("no $key")

private class Column(val name: String, val type: String)

private suspend fun columns(c: PooledConnection, table: String): List<Column> =
    c.usePrepared("PRAGMA table_info(`$table`)") { s ->
        buildList { while (s.step()) add(Column(s.getText(1), s.getText(2).uppercase())) }
    }

private suspend fun exec(c: PooledConnection, sql: String) = c.usePrepared(sql) { it.step() }

private fun read(s: SQLiteStatement, i: Int, col: Column): JsonElement = when {
    s.isNull(i) -> JsonNull
    col.type.contains("INT") -> JsonPrimitive(s.getLong(i))
    col.type.contains("REAL") -> JsonPrimitive(s.getDouble(i))
    else -> JsonPrimitive(s.getText(i))
}

private fun bind(s: SQLiteStatement, index: Int, col: Column, v: JsonElement) {
    if (v is JsonNull) return s.bindNull(index)
    val p = v as? JsonPrimitive ?: throw BackupException("${col.name}: not a single value")
    when {
        col.type.contains("INT") -> s.bindLong(index, p.longOrNull ?: throw BackupException("${col.name}: not an integer"))
        col.type.contains("REAL") -> s.bindDouble(index, p.doubleOrNull ?: throw BackupException("${col.name}: not a number"))
        else -> s.bindText(index, p.content)
    }
}
