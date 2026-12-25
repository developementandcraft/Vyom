package com.vyom.agent

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONObject
import java.util.Locale

class ChatMemory(context: Context) :
    SQLiteOpenHelper(context.applicationContext, DATABASE_NAME, null, DATABASE_VERSION) {

    companion object {
        private const val DATABASE_NAME = "vyom_memory.db"
        private const val DATABASE_VERSION = 2
        private const val TABLE_MESSAGES = "messages"
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE $TABLE_MESSAGES (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                role TEXT NOT NULL,
                content TEXT NOT NULL,
                created_at INTEGER NOT NULL,
                thread_id INTEGER NOT NULL DEFAULT 1
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE $TABLE_MESSAGES ADD COLUMN thread_id INTEGER NOT NULL DEFAULT 1")
        }
    }

    @Synchronized
    fun recentMessages(limit: Int = 24): List<JSONObject> {
        val currentThread = readableDatabase.rawQuery(
            "SELECT COALESCE(MAX(thread_id), 1) FROM $TABLE_MESSAGES",
            null
        ).use { cursor ->
            if (cursor.moveToFirst()) cursor.getLong(0) else 1L
        }
        val messages = mutableListOf<JSONObject>()
        readableDatabase.query(
            TABLE_MESSAGES,
            arrayOf("role", "content"),
            "thread_id = ?",
            arrayOf(currentThread.toString()),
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
    fun contextFor(userMessage: String, limit: Int = 12): List<JSONObject> {
        return if (isFollowUp(userMessage)) recentMessages(limit) else emptyList()
    }

    @Synchronized
    fun remember(userMessage: String, assistantMessage: String) {
        if (userMessage.isBlank() || assistantMessage.isBlank()) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            val latestThread = db.rawQuery(
                "SELECT COALESCE(MAX(thread_id), 0) FROM $TABLE_MESSAGES",
                null
            ).use { cursor ->
                if (cursor.moveToFirst()) cursor.getLong(0) else 0L
            }
            val threadId = if (isFollowUp(userMessage) && latestThread > 0) {
                latestThread
            } else {
                latestThread + 1
            }
            insertMessage(db, "user", userMessage, threadId)
            insertMessage(db, "model", assistantMessage, threadId)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    @Synchronized
    fun clear() {
        writableDatabase.delete(TABLE_MESSAGES, null, null)
    }

    private fun insertMessage(db: SQLiteDatabase, role: String, content: String, threadId: Long) {
        db.insertOrThrow(
            TABLE_MESSAGES,
            null,
            ContentValues().apply {
                put("role", role)
                put("content", content)
                put("created_at", System.currentTimeMillis())
                put("thread_id", threadId)
            }
        )
    }

    private fun isFollowUp(message: String): Boolean {
        val text = message.trim().lowercase(Locale.ROOT)
        val words = text.split(Regex("\\s+")).filter(String::isNotBlank)
        if (words.size > 12) return false
        if (Regex("""^(?:and|aur|phir|also)\s*[?.!]*$""").matches(text)) return true
        return Regex(
            """^(?:and\s+(?:he|she|it|his|her|their|that|this|then)\b|aur\s+(?:uska|uski|uske|iska|iski|iske|unka|unki|unke|yeh|ye|woh|voh|vo)\b|also\s+(?:he|she|it|his|her|their|that|this)\b|what about\b|how about\b|tell me more\b|explain more\b|aur batao\b|aur detail\b|uska\b|uski\b|uske\b|iska\b|iski\b|iske\b|unka\b|unki\b|unke\b|yeh\b|ye\b|woh\b|voh\b|vo\b|us\b|usse\b|isse\b|issey\b|kitna\b|kab\b|kahan\b|kyun\b|kaise\b|how so\b|when was he\b|when was she\b|where is he\b|where is she\b|what did he\b|what did she\b|his\b|her\b|their\b|it\b|he\b|she\b|they\b)"""
        ).containsMatchIn(text)
    }
}
