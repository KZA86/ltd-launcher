package com.focolauncher.app.data

import android.content.Context
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Exporta/importa todos os dados do To!Do num .zip: o banco (foco.db) e as SharedPreferences.
 * Serve para backup e para trocar de aparelho ou de assinatura do APK.
 */
object Backup {
    private const val DB = "foco.db"
    private const val PREFS = "prefs/"
    private const val MAX_BYTES = 50L * 1024 * 1024
    private val SQLITE_HEADER = "SQLite format 3\u0000".toByteArray()

    /** Nomes aceitos dentro do zip: o banco e arquivos de prefs sem subpasta (impede escrever fora da pasta). */
    fun allowed(name: String) = name == DB || Regex("prefs/[A-Za-z0-9_.-]+\\.xml").matches(name) && !name.contains("..")

    fun isSqlite(head: ByteArray) = head.size >= SQLITE_HEADER.size && head.copyOf(SQLITE_HEADER.size).contentEquals(SQLITE_HEADER)

    private fun prefsDir(c: Context) = File(c.applicationInfo.dataDir, "shared_prefs")

    fun export(c: Context, out: OutputStream) {
        // Passa o conteúdo do WAL para o arquivo principal, senão o zip sai sem as últimas mudanças.
        Db(c.applicationContext).apply {
            writableDatabase.rawQuery("PRAGMA wal_checkpoint(TRUNCATE)", null).use { it.moveToFirst() }
            close()
        }
        ZipOutputStream(out).use { zip ->
            fun put(name: String, f: File) {
                zip.putNextEntry(ZipEntry(name)); f.inputStream().use { it.copyTo(zip) }; zip.closeEntry()
            }
            put(DB, c.getDatabasePath(DB))
            prefsDir(c).listFiles { f -> f.name.endsWith(".xml") }?.forEach { put(PREFS + it.name, it) }
        }
    }

    /**
     * Lê o zip inteiro para a memória e valida antes de tocar em qualquer arquivo;
     * só então substitui. Retorna false se não for um backup do To!Do (nada é alterado).
     * Depois de true, o processo precisa reiniciar (prefs e banco ficam em cache).
     */
    fun import(c: Context, input: InputStream): Boolean {
        val files = LinkedHashMap<String, ByteArray>()
        var total = 0L
        ZipInputStream(input).use { zip ->
            while (true) {
                val e = zip.nextEntry ?: break
                if (e.isDirectory) continue
                if (!allowed(e.name)) return false
                val bytes = zip.readBytes()
                total += bytes.size
                if (total > MAX_BYTES) return false
                files[e.name] = bytes
            }
        }
        val db = files[DB] ?: return false
        if (!isSqlite(db)) return false

        val dbFile = c.getDatabasePath(DB)
        listOf("-wal", "-shm", "-journal").forEach { File(dbFile.path + it).delete() }
        dbFile.writeBytes(db)
        val dir = prefsDir(c).apply { mkdirs() }
        files.filterKeys { it.startsWith(PREFS) }.forEach { (name, bytes) ->
            File(dir, name.removePrefix(PREFS)).writeBytes(bytes)
        }
        return true
    }
}
