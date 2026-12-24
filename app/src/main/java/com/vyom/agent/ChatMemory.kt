package com.vyom.agent

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONObject

class ChatMemory(context: Context) :
    SQLiteOpenHelper(context.applicationContext, DATABASE_NAME, null, DATABASE_VERSION) {

    companion object {
        private const val DATABASE_NAME = "vyom_memory.db"
        private const val DATABASE_VERSION = 1
        private const val TABLE_MESSAGES = "messages"
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE $TABLE_MESSAGES (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                role TEXT NOT NULL,
                content TEXT NOT NULL,
                created_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    @Synchronized
    fun recentMessages(limit: Int = 24): List<JSONObject> {
        val messages = mutableListOf<JSONObject>()
        readableDatabase.query(
            TABLE_MESSAGES,
            arrayOf("role", "content"),
            null,
            null,
            null,
            null,
            "id DESC",
            limit.toString()
        ).use { cursor ->
            while (cursor.moveToNext()) {
                messages += JSONObject()
                    .put("role", cursor.getString(0))
                    .put("content", cursor.getString(1))
            }
        }
        return messages.asReversed()
    }

    @Synchronized
    fun remember(userMessage: String, assistantMessage: String) {
        if (userMessage.isBlank() || assistantMessage.isBlank()) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            insertMessage(db, "user", userMessage)
            insertMessage(db, "model", assistantMessage)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    @Synchronized
    fun clear() {
        writableDatabase.delete(TABLE_MESSAGES, null, null)
    }

    private fun insertMessage(db: SQLiteDatabase, role: String, content: String) {
        db.insertOrThrow(
            TABLE_MESSAGES,
            null,
            ContentValues().apply {
                put("role", role)
                put("content", content)
                put("created_at", System.currentTimeMillis())
            }
        )
    }
}
