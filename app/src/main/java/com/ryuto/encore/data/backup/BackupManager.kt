package com.ryuto.encore.data.backup

import android.content.Context
import com.ryuto.encore.i18n.tr
import android.content.Intent
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.work.WorkManager
import com.ryuto.encore.data.db.EncoreDatabase
import com.ryuto.encore.data.spotify.SpotifyStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.time.Instant
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

private val Context.backupDataStore by preferencesDataStore(
    name = "encore_backup",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

@Serializable
data class BackupCounts(val plays: Long, val trackMeta: Long, val artistMeta: Long, val insightCards: Long)

@Serializable
data class BackupManifest(
    val format: Int = FORMAT,
    val app: String = "Encore",
    val schemaVersion: Int,
    val identityHash: String? = null,
    val createdAt: String,
    val createdAtMs: Long,
    val appVersionName: String? = null,
    val appVersionCode: Long = 0,
    val counts: BackupCounts,
    val playsFrom: Long? = null,
    val playsTo: Long? = null,
    val files: List<String> = emptyList(),
    val spotifyClientId: String? = null,
) {
    companion object {
        const val FORMAT = 1
    }
}

class BackupException(message: String) : IOException(message)

class RestoreCandidate internal constructor(val manifest: BackupManifest, internal val dbFile: File)

/**
 * Room の DB ファイルを ZIP に保存・復元する。Spotify の Client Secret とトークンは DataStore にあり、ZIP には含まれない
 * （Client ID だけは、ユーザーが選んだときに manifest に入れる）。
 * 復元する ZIP は信頼できない入力として扱い、大きさ・形式・中身を確かめてから差し替える。完了後はアプリの再起動が必要。
 */
class BackupManager(
    context: Context,
    private val database: RoomDatabase,
    private val spotifyStore: SpotifyStore,
    private val onRestored: suspend () -> Unit = {},
) {
    private val appContext = context.applicationContext
    private val dataStore = appContext.backupDataStore
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true; encodeDefaults = true }

    private object Keys {
        val lastBackupAt = longPreferencesKey("last_backup_at")
        val includeClientId = booleanPreferencesKey("include_client_id")
    }

    val lastBackupAt: Flow<Long?> = dataStore.data.map { it[Keys.lastBackupAt] }
    val includeClientId: Flow<Boolean> = dataStore.data.map { it[Keys.includeClientId] ?: false }

    suspend fun setIncludeClientId(value: Boolean) = dataStore.edit { it[Keys.includeClientId] = value }

    private val dbName: String get() = database.openHelper.databaseName ?: EncoreDatabase.NAME
    private val dbFile: File get() = appContext.getDatabasePath(dbName)

    suspend fun backup(target: Uri, includeClientId: Boolean): BackupManifest = withContext(Dispatchers.IO) {
        val clientId = if (includeClientId) spotifyStore.clientId()?.takeIf(::isValidClientId) else null
        val staging = File(appContext.cacheDir, "backup").apply { deleteRecursively(); mkdirs() }
        try {
            val db = database.openHelper.writableDatabase
            db.query("PRAGMA wal_checkpoint(FULL)").use { it.moveToFirst() }
            val manifest: BackupManifest
            val staged: List<File>
            // 書き込みロックを持ったまま手元にコピーし、途中で自動チェックポイントが本体を書き換えないようにする。
            // SQLite のトランザクションはスレッドに紐づくため、この間は suspend しない（保存先への書き出しはロックの外で行う）
            db.beginTransaction()
            try {
                val files = listOf(dbFile, File(dbFile.path + "-wal")).filter { it.exists() && it.length() > 0 }
                staged = files.map { it.copyTo(File(staging, it.name), overwrite = true) }
                manifest = BackupManifest(
                    schemaVersion = db.version,
                    identityHash = identityHash(db),
                    createdAt = Instant.now().toString(),
                    createdAtMs = System.currentTimeMillis(),
                    appVersionName = packageInfo()?.versionName,
                    appVersionCode = packageInfo()?.longVersionCode ?: 0,
                    counts = counts(db),
                    playsFrom = longOrNull(db, "SELECT MIN(ts) FROM plays"),
                    playsTo = longOrNull(db, "SELECT MAX(ts) FROM plays"),
                    files = files.map { DB_DIR + it.name },
                    spotifyClientId = clientId,
                )
            } finally {
                db.endTransaction()
            }
            val output = appContext.contentResolver.openOutputStream(target, "wt")
                ?: throw BackupException(tr("保存先を開けませんでした", "Couldn't open the destination"))
            ZipOutputStream(output.buffered()).use { zip ->
                zip.putNextEntry(ZipEntry(MANIFEST))
                zip.write(json.encodeToString(BackupManifest.serializer(), manifest).toByteArray())
                zip.closeEntry()
                staged.forEach { file ->
                    zip.putNextEntry(ZipEntry(DB_DIR + file.name))
                    file.inputStream().use { it.copyTo(zip, BUFFER) }
                    zip.closeEntry()
                }
            }
            dataStore.edit { it[Keys.lastBackupAt] = manifest.createdAtMs }
            manifest
        } finally {
            staging.deleteRecursively()
        }
    }

    suspend fun inspect(source: Uri): RestoreCandidate = withContext(Dispatchers.IO) {
        val dir = File(appContext.cacheDir, RESTORE_DIR).apply { deleteRecursively(); mkdirs() }
        try {
            inspectInto(dir, source)
        } catch (e: Exception) {
            dir.deleteRecursively()
            throw when (e) {
                is BackupException -> e
                is IOException -> BackupException(tr("ZIP を読み込めませんでした（${e.message ?: "形式が不正です"}）", "Couldn't read the ZIP (${e.message ?: "invalid format"})"))
                else -> BackupException(tr("バックアップを確認できませんでした（${e::class.simpleName}）", "Couldn't verify the backup (${e::class.simpleName})"))
            }
        }
    }

    private fun inspectInto(dir: File, source: Uri): RestoreCandidate {
        val main = File(dir, "restore.db")
        val wal = File(dir, "restore.db-wal")
        var manifestText: String? = null
        val input = appContext.contentResolver.openInputStream(source) ?: throw BackupException(tr("ファイルを開けませんでした", "Couldn't open the file"))
        ZipInputStream(input.buffered()).use { zip ->
            var entries = 0
            while (true) {
                val entry = zip.nextEntry ?: break
                if (++entries > MAX_ENTRIES) throw BackupException(tr("Encore のバックアップではありません（ファイルが多すぎます）", "Not an Encore backup (too many files)"))
                when (entry.name) {
                    MANIFEST -> manifestText = zip.readLimited(MAX_MANIFEST_BYTES).toString(Charsets.UTF_8)
                    DB_DIR + dbName -> main.outputStream().use { zip.copyLimited(it, MAX_DB_BYTES) }
                    "$DB_DIR$dbName-wal" -> wal.outputStream().use { zip.copyLimited(it, MAX_DB_BYTES) }
                }
                zip.closeEntry()
            }
        }

        val parsed = manifestText?.let { runCatching { json.decodeFromString(BackupManifest.serializer(), it) }.getOrNull() }
            ?: throw BackupException(tr("Encore のバックアップではありません（manifest.json がありません）", "Not an Encore backup (manifest.json is missing)"))
        if (parsed.app != "Encore") throw BackupException(tr("Encore のバックアップではありません", "Not an Encore backup"))
        if (parsed.format > BackupManifest.FORMAT) throw BackupException(tr("新しいバージョンの Encore で作成されたバックアップです。アプリを更新してください", "This backup was created by a newer version of Encore. Please update the app."))
        val currentVersion = database.openHelper.readableDatabase.version
        if (parsed.schemaVersion > currentVersion) {
            throw BackupException(tr("データの形式が違います（バックアップ: v${parsed.schemaVersion} / このアプリ: v$currentVersion）", "Data format mismatch (backup: v${parsed.schemaVersion} / this app: v$currentVersion)"))
        }
        if (!main.exists() || !isSqlite(main)) throw BackupException(tr("バックアップにデータベースが含まれていません", "The backup doesn't contain a database"))

        // WAL を本体に取り込み、1 ファイルにしてから中身を確かめる
        try {
            SQLiteDatabase.openDatabase(main.path, null, SQLiteDatabase.OPEN_READWRITE).use { db ->
                db.rawQuery("PRAGMA wal_checkpoint(TRUNCATE)", null).use { it.moveToFirst() }
                val check = db.rawQuery("PRAGMA quick_check", null).use { if (it.moveToFirst()) it.getString(0) else null }
                if (check != "ok") throw BackupException(tr("バックアップのデータが壊れています", "The backup data is corrupted"))
                val version = db.version
                if (version < 1 || version > currentVersion) throw BackupException(tr("データの形式が違います（v$version）", "Data format mismatch (v$version)"))
                // 復元後に勝手に動く SQL（トリガー・ビュー）は Encore では作らない
                val extras = db.rawQuery("SELECT COUNT(*) FROM sqlite_master WHERE type IN ('trigger', 'view')", null)
                    .use { if (it.moveToFirst()) it.getInt(0) else 0 }
                if (extras > 0) throw BackupException(tr("Encore のバックアップではありません（想定外のデータが含まれています）", "Not an Encore backup (contains unexpected data)"))
            }
        } catch (e: BackupException) {
            throw e
        } catch (e: Exception) {
            throw BackupException(tr("バックアップのデータを開けませんでした（${e.message ?: e::class.simpleName}）", "Couldn't open the backup data (${e.message ?: e::class.simpleName})"))
        }
        deleteSidecars(main)

        val counts = validateWithRoom(main)
        deleteSidecars(main)
        val manifest = parsed.copy(
            counts = counts.first,
            playsFrom = counts.second,
            playsTo = counts.third,
            spotifyClientId = parsed.spotifyClientId?.takeIf(::isValidClientId),
        )
        return RestoreCandidate(manifest, main)
    }

    private fun validateWithRoom(file: File): Triple<BackupCounts, Long?, Long?> {
        val candidate = try {
            Room.databaseBuilder(appContext, EncoreDatabase::class.java, file.absolutePath)
                .addMigrations(*EncoreDatabase.MIGRATIONS)
                .setJournalMode(RoomDatabase.JournalMode.TRUNCATE)
                .build()
        } catch (e: Exception) {
            throw BackupException(tr("バックアップのデータを開けませんでした（${e::class.simpleName}）", "Couldn't open the backup data (${e::class.simpleName})"))
        }
        try {
            val db = try {
                candidate.openHelper.writableDatabase
            } catch (_: Exception) {
                throw BackupException(tr("このバージョンの Encore では読み込めないバックアップです", "This backup can't be read by this version of Encore"))
            }
            val live = database.openHelper.readableDatabase
            for (table in TABLES) {
                val expected = columns(live, table)
                if (expected.isEmpty() || columns(db, table) != expected) {
                    throw BackupException(tr("データの形式が一致しません（$table）", "Data format doesn't match ($table)"))
                }
                checkValues(db, table, expected)
            }
            // 画像として読み込む URL は https のものだけ残す（ローカルのファイルなどを指していたら捨てる）
            db.execSQL("UPDATE track_meta SET albumImageUrl = NULL WHERE albumImageUrl IS NOT NULL AND albumImageUrl NOT LIKE 'https://%'")
            db.execSQL("UPDATE artist_meta SET imageUrl = NULL WHERE imageUrl IS NOT NULL AND imageUrl NOT LIKE 'https://%'")
            return Triple(counts(db), longOrNull(db, "SELECT MIN(ts) FROM plays"), longOrNull(db, "SELECT MAX(ts) FROM plays"))
        } finally {
            candidate.close()
        }
    }

    private data class Column(val name: String, val type: String, val notNull: Boolean, val pk: Int)

    private fun columns(db: SupportSQLiteDatabase, table: String): Set<Column> =
        db.query("PRAGMA table_info(`$table`)").use { c ->
            buildSet {
                while (c.moveToNext()) {
                    add(Column(c.getString(1), c.getString(2).uppercase(), c.getInt(3) != 0, c.getInt(5)))
                }
            }
        }

    private fun checkValues(db: SupportSQLiteDatabase, table: String, columns: Set<Column>) {
        val conditions = columns.mapNotNull { col ->
            val name = "`${col.name}`"
            when (col.type) {
                "TEXT" -> "($name IS NOT NULL AND (typeof($name) != 'text' OR length($name) > $MAX_TEXT_CHARS))"
                "INTEGER" -> "($name IS NOT NULL AND typeof($name) != 'integer')"
                else -> null
            }
        }
        if (conditions.isEmpty()) return
        val bad = db.query("SELECT EXISTS(SELECT 1 FROM `$table` WHERE ${conditions.joinToString(" OR ")})").use {
            it.moveToFirst() && it.getInt(0) != 0
        }
        if (bad) throw BackupException(tr("バックアップに読み込めない値が含まれています（$table）", "The backup contains values that can't be read ($table)"))
    }

    /**
     * 現在の DB を閉じて差し替える。差し替え前のファイルは databases/restore-previous に退避し、
     * 失敗したら戻す（成功したら消す）。成功後は [restartApp] で再起動すること（DB は閉じたまま）。
     */
    suspend fun apply(candidate: RestoreCandidate) = withContext(Dispatchers.IO) {
        val target = dbFile
        val dir = target.parentFile ?: throw BackupException(tr("保存先が見つかりません", "Destination not found"))
        val staged = File(dir, "$dbName.restoring")
        candidate.dbFile.copyTo(staged, overwrite = true)

        // 差し替え中にバックグラウンドの処理が DB を開き直さないよう止める（再起動後に予約し直される）
        runCatching { WorkManager.getInstance(appContext).cancelAllWork().result.get() }

        val previous = File(dir, PREVIOUS_DIR).apply { deleteRecursively(); mkdirs() }
        database.close()
        val moved = ArrayList<Pair<File, File>>()
        try {
            for (suffix in SIDECARS) {
                val file = File(target.path + suffix)
                if (!file.exists()) continue
                val dest = File(previous, file.name)
                if (!file.renameTo(dest)) throw BackupException(tr("現在のデータを退避できませんでした", "Couldn't set aside the current data"))
                moved += file to dest
            }
            // 閉じた後に開き直されてできたファイルが残っていると、新しい本体と食い違うので消す
            SIDECARS.forEach { File(target.path + it).delete() }
            if (!staged.renameTo(target)) throw BackupException(tr("データを置き換えられませんでした", "Couldn't replace the data"))
            SIDECARS.drop(1).forEach { File(target.path + it).delete() }
        } catch (e: Exception) {
            File(target.path).takeIf { moved.isNotEmpty() && it.exists() }?.delete()
            moved.forEach { (original, backup) -> backup.renameTo(original) }
            staged.delete()
            throw if (e is BackupException) e else BackupException(tr("復元に失敗しました（${e.message}）", "Restore failed (${e.message})"))
        }
        previous.deleteRecursively()
        candidate.dbFile.parentFile?.deleteRecursively()

        candidate.manifest.spotifyClientId?.let { id ->
            if (spotifyStore.clientId().isNullOrBlank()) spotifyStore.setClientId(id)
        }
        onRestored()
    }

    fun discard(candidate: RestoreCandidate) {
        candidate.dbFile.parentFile?.deleteRecursively()
    }

    private fun identityHash(db: SupportSQLiteDatabase): String? = runCatching {
        db.query("SELECT identity_hash FROM room_master_table LIMIT 1").use {
            if (it.moveToFirst()) it.getString(0) else null
        }
    }.getOrNull()

    private fun counts(db: SupportSQLiteDatabase) = BackupCounts(
        plays = longOrNull(db, "SELECT COUNT(*) FROM plays") ?: 0L,
        trackMeta = longOrNull(db, "SELECT COUNT(*) FROM track_meta") ?: 0L,
        artistMeta = longOrNull(db, "SELECT COUNT(*) FROM artist_meta") ?: 0L,
        insightCards = longOrNull(db, "SELECT COUNT(*) FROM insight_cards") ?: 0L,
    )

    private fun longOrNull(db: SupportSQLiteDatabase, sql: String): Long? = db.query(sql).use {
        if (it.moveToFirst() && !it.isNull(0)) it.getLong(0) else null
    }

    private fun isSqlite(file: File): Boolean = file.inputStream().use { input ->
        val header = ByteArray(16)
        input.read(header) == 16 && String(header, 0, 15, Charsets.US_ASCII) == "SQLite format 3"
    }

    private fun deleteSidecars(main: File) = SIDECARS.drop(1).forEach { File(main.path + it).delete() }

    private fun isValidClientId(id: String) = CLIENT_ID.matches(id)

    private fun packageInfo() = runCatching { appContext.packageManager.getPackageInfo(appContext.packageName, 0) }.getOrNull()

    private fun InputStream.readLimited(max: Long): ByteArray =
        java.io.ByteArrayOutputStream().also { copyLimited(it, max) }.toByteArray()

    private fun InputStream.copyLimited(out: OutputStream, max: Long) {
        val buffer = ByteArray(BUFFER)
        var total = 0L
        while (true) {
            val n = read(buffer)
            if (n < 0) break
            total += n
            if (total > max) throw BackupException(tr("バックアップのファイルが大きすぎます", "The backup file is too large"))
            out.write(buffer, 0, n)
        }
    }

    companion object {
        private const val MANIFEST = "manifest.json"
        private const val DB_DIR = "database/"
        private const val RESTORE_DIR = "restore"
        private const val PREVIOUS_DIR = "restore-previous"
        private const val BUFFER = 64 * 1024
        private const val MAX_ENTRIES = 64
        private const val MAX_MANIFEST_BYTES = 64L * 1024
        private const val MAX_DB_BYTES = 2L * 1024 * 1024 * 1024
        private const val MAX_TEXT_CHARS = 256 * 1024
        private val SIDECARS = listOf("", "-wal", "-shm", "-journal")
        private val TABLES = listOf("plays", "track_meta", "artist_meta", "insight_cards")
        private val CLIENT_ID = Regex("""[A-Za-z0-9]{1,64}""")

        fun fileName(now: java.time.LocalDate = java.time.LocalDate.now()): String =
            "encore-backup-%04d%02d%02d.zip".format(now.year, now.monthValue, now.dayOfMonth)

        fun restartApp(context: Context) {
            val launch = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return
            context.startActivity(Intent.makeRestartActivityTask(launch.component))
            Runtime.getRuntime().exit(0)
        }
    }
}
