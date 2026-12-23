package com.focolauncher.app.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

data class Folder(val id: Long, val name: String)

/**
 * Banco local (SQLite puro, sem Room). Guarda pastas, apps ocultos e contagem de aberturas.
 * Apps são identificados pela chave "pacote/atividade".
 */
class Db(context: Context) : SQLiteOpenHelper(context, "foco.db", null, 5) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE folder(id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL)")
        db.execSQL("CREATE TABLE app_folder(app_key TEXT PRIMARY KEY, folder_id INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE app_hidden(app_key TEXT PRIMARY KEY)")
        db.execSQL("CREATE TABLE app_launch(app_key TEXT PRIMARY KEY, count INTEGER NOT NULL DEFAULT 0, last INTEGER NOT NULL DEFAULT 0)")
        TaskTables.create(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) { TaskTables.create(db); return } // cria já na versão atual
        if (oldVersion < 3) TaskTables.migrateMonthlyToMarks(db) // v3: meta mensal com horário
        if (oldVersion < 4) TaskTables.migrateV4(db)            // v4: prioridade, estudo, foco
        if (oldVersion < 5) ReviewTables.migrateV5(db)          // v5: lembretes de revisão
    }

    // ---------- Pastas ----------
    fun folders(): List<Folder> = readableDatabase
        .rawQuery("SELECT id, name FROM folder ORDER BY name COLLATE NOCASE", null).use { c ->
            buildList { while (c.moveToNext()) add(Folder(c.getLong(0), c.getString(1))) }
        }

    fun createFolder(name: String): Long =
        writableDatabase.insert("folder", null, ContentValues().apply { put("name", name) })

    fun renameFolder(id: Long, name: String) {
        writableDatabase.update("folder", ContentValues().apply { put("name", name) }, "id=?", arrayOf("$id"))
    }

    fun deleteFolder(id: Long) {
        writableDatabase.apply {
            delete("app_folder", "folder_id=?", arrayOf("$id"))
            delete("folder", "id=?", arrayOf("$id"))
        }
    }

    fun appFolders(): Map<String, Long> = readableDatabase
        .rawQuery("SELECT app_key, folder_id FROM app_folder", null).use { c ->
            buildMap { while (c.moveToNext()) put(c.getString(0), c.getLong(1)) }
        }

    fun setAppFolder(appKey: String, folderId: Long?) {
        if (folderId == null) {
            writableDatabase.delete("app_folder", "app_key=?", arrayOf(appKey))
        } else {
            writableDatabase.insertWithOnConflict(
                "app_folder", null,
                ContentValues().apply { put("app_key", appKey); put("folder_id", folderId) },
                SQLiteDatabase.CONFLICT_REPLACE
            )
        }
    }

    // ---------- Ocultos ----------
    fun hidden(): Set<String> = readableDatabase
        .rawQuery("SELECT app_key FROM app_hidden", null).use { c ->
            buildSet { while (c.moveToNext()) add(c.getString(0)) }
        }

    fun setHidden(appKey: String, hidden: Boolean) {
        if (hidden) writableDatabase.insertWithOnConflict(
            "app_hidden", null, ContentValues().apply { put("app_key", appKey) },
            SQLiteDatabase.CONFLICT_IGNORE
        ) else writableDatabase.delete("app_hidden", "app_key=?", arrayOf(appKey))
    }

    // ---------- Aberturas (para ordenar a busca) ----------
    fun launchCounts(): Map<String, Int> = readableDatabase
        .rawQuery("SELECT app_key, count FROM app_launch", null).use { c ->
            buildMap { while (c.moveToNext()) put(c.getString(0), c.getInt(1)) }
        }

    fun recordLaunch(appKey: String) {
        // Sem UPSERT: o SQLite do Android 8 (API 26) é anterior à versão 3.24.
        val db = writableDatabase
        val now = System.currentTimeMillis()
        db.execSQL("UPDATE app_launch SET count = count + 1, last = ? WHERE app_key = ?", arrayOf<Any>(now, appKey))
        db.execSQL("INSERT OR IGNORE INTO app_launch(app_key, count, last) VALUES(?, 1, ?)", arrayOf<Any>(appKey, now))
    }
}
