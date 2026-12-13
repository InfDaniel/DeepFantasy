package story.runtime

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import story.contracts.*
import java.io.File
import java.io.Closeable
import java.io.RandomAccessFile

typealias Row = Map<String,String?>
fun Row.s(key: String): String = getValue(key)!!
fun Row.n(key: String): Long = s(key).toLong()
class Database(file: File, migration: String) : Closeable {
    private val lockFile = RandomAccessFile(File(file.absolutePath + ".lock"),"rw")
    private val lock = try { requireNotNull(lockFile.channel.tryLock()) { "Database already in use" } }
        catch (e: Exception) { lockFile.close(); throw e }
    private val connection: SQLiteConnection = try { BundledSQLiteDriver().open(file.absolutePath) }
        catch(e: Throwable) { lock.release(); lockFile.close(); throw e }
    init {
        try {
            run("PRAGMA journal_mode=WAL")
            run("PRAGMA synchronous=FULL")
            run("PRAGMA foreign_keys=ON")
            val version = one("PRAGMA user_version")!!.values.first()!!.toInt()
            val host = migration == "host_v1.sql"
            require(version in 0..(if (host) 3 else 2)) { "Unsupported database version" }
            val scripts = buildList {
                if (version == 0) add(migration)
                if (host && version < 2) add("host_v2.sql")
            }
            for (script in scripts) {
                val sql = StringBuilder()
                for (line in resource(script).lines()) {
                    val trimmed = line.trim()
                    if (trimmed.isEmpty() || trimmed.startsWith("--")) continue
                    sql.appendLine(line)
                    if (trimmed.endsWith(";")) { run(sql.toString()); sql.clear() }
                }
                require(sql.isBlank())
            }
            if (version < (if (host) 3 else 2)) expandLanguages(host)
        } catch (e: Throwable) { close(); throw e }
    }
    /** Rebuild constrained tables using SQLite's documented create/copy/drop/rename sequence. */
    private fun expandLanguages(host: Boolean) {
        val codes = "('zh-CN','en','zh-TW','ja-JP','ko-KR','es-ES','tr-TR','ru-RU','fr-FR','de-DE')"
        run("PRAGMA foreign_keys=OFF")
        run("PRAGMA legacy_alter_table=ON")
        try {
            tx {
                for (name in if (host) listOf("world_version", "room") else listOf("client_preference")) {
                    val ddl = one("SELECT sql FROM sqlite_master WHERE type='table' AND name=?", name)!!.s("sql")
                    val dependent = rows("SELECT sql FROM sqlite_master WHERE tbl_name=? AND type IN ('index','trigger') AND sql IS NOT NULL", name)
                    run(ddl.replaceFirst("CREATE TABLE $name", "CREATE TABLE ${name}_languages").replace("('zh-CN','en')", codes))
                    run("INSERT INTO ${name}_languages SELECT * FROM $name")
                    run("DROP TABLE $name")
                    run("ALTER TABLE ${name}_languages RENAME TO $name")
                    dependent.forEach { run(it.s("sql")) }
                }
                check(rows("PRAGMA foreign_key_check").isEmpty()) { "Language migration failed integrity check" }
                run("PRAGMA user_version=${if (host) 3 else 2}")
            }
        } finally {
            run("PRAGMA legacy_alter_table=OFF")
            run("PRAGMA foreign_keys=ON")
        }
    }
    @Synchronized fun rows(sql: String, vararg args: Any?): List<Row> = connection.prepare(sql).use { stmt ->
        args.forEachIndexed { i, v -> when(v) {
            null -> stmt.bindNull(i+1)
            is Number -> stmt.bindLong(i+1,v.toLong())
            else -> stmt.bindText(i+1,v.toString())
        } }
        buildList { while (stmt.step()) add(buildMap { for (i in 0 until stmt.getColumnCount()) put(stmt.getColumnName(i),if (stmt.isNull(i)) null else stmt.getText(i)) }) }
    }
    fun one(sql: String, vararg args: Any?) = rows(sql,*args).firstOrNull()
    fun run(sql: String, vararg args: Any?) { rows(sql,*args) }
    @Synchronized fun <T> tx(block: () -> T): T {
        run("BEGIN IMMEDIATE")
        try { val result = block(); run("COMMIT"); return result }
        catch (t: Throwable) { run("ROLLBACK"); throw t }
    }
    @Synchronized override fun close() { try { connection.close() } finally { lock.release(); lockFile.close() } }
}
