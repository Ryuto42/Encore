package com.ryuto.encore.domain

import android.database.Cursor
import androidx.room.RoomDatabase
import androidx.sqlite.db.SimpleSQLiteQuery

/** 集計用の生 SQL。ウィンドウ関数などを使うため Room の DAO ではなく直接実行する（呼び出しは IO スレッドで）。 */
class RawQueries(private val db: RoomDatabase) {

    fun <T> rows(sql: String, vararg args: Any?, map: (Cursor) -> T): List<T> =
        db.query(SimpleSQLiteQuery(sql, args), null).use { c ->
            buildList { while (c.moveToNext()) add(map(c)) }
        }

    fun <T> one(sql: String, vararg args: Any?, map: (Cursor) -> T): T? =
        db.query(SimpleSQLiteQuery(sql, args), null).use { c -> if (c.moveToFirst()) map(c) else null }

    fun forEach(sql: String, vararg args: Any?, block: (Cursor) -> Unit) {
        db.query(SimpleSQLiteQuery(sql, args), null).use { c -> while (c.moveToNext()) block(c) }
    }

    fun long(sql: String, vararg args: Any?): Long = one(sql, *args) { it.getLong(0) } ?: 0L
}

fun Cursor.str(i: Int): String? = if (isNull(i)) null else getString(i)
