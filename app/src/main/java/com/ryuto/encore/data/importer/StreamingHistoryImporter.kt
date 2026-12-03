package com.ryuto.encore.data.importer

import android.content.Context
import com.ryuto.encore.i18n.tr
import android.net.Uri
import android.provider.OpenableColumns
import android.util.JsonReader
import android.util.JsonToken
import androidx.documentfile.provider.DocumentFile
import com.ryuto.encore.data.db.PlayDao
import com.ryuto.encore.data.db.PlayEntity
import com.ryuto.encore.data.db.PlayKind
import com.ryuto.encore.data.db.PlaySource
import java.io.FileInputStream
import java.io.FilterInputStream
import java.io.InputStream
import java.io.InputStreamReader
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.time.Instant
import java.util.zip.ZipInputStream

enum class ImportPhase { CHECKING, IMPORTING }

data class ImportProgress(
    val bytesRead: Long,
    val bytesTotal: Long,
    val rowsRead: Int,
    val rowsInserted: Int,
    val currentFile: String?,
    val phase: ImportPhase = ImportPhase.IMPORTING,
    val filesSkipped: Int = 0,
) {
    val fraction: Float get() = if (bytesTotal <= 0) 0f else (bytesRead.toFloat() / bytesTotal).coerceIn(0f, 1f)
}

/**
 * rowsExisting は「既に取り込み済みだった行」（INSERT OR IGNORE で弾かれた行）。
 * filesSkipped は前回と同一の指紋だったためパースを省略したファイル数。insertedFrom/To は追加された行の最古・最新。
 */
data class ImportResult(
    val files: Int,
    val rowsRead: Int,
    val rowsInserted: Int,
    val rowsExisting: Int = 0,
    val filesSkipped: Int = 0,
    val insertedFrom: Long? = null,
    val insertedTo: Long? = null,
)

class NoHistoryFilesException : Exception(tr("Streaming_History_*.json が見つかりませんでした", "No Streaming_History_*.json files were found"))

/**
 * Spotify「拡張ストリーミング履歴」(Streaming_History_Audio_*.json / Streaming_History_Video_*.json) を取り込む。
 * 120MB 規模になるため JsonReader で逐次パースし、バッチで INSERT OR IGNORE する。ip_addr は保存しない。
 * 前回と同じファイル（指紋が一致）はパースごと省略する。
 */
class StreamingHistoryImporter(
    private val context: Context,
    private val dao: PlayDao,
) {
    private val fileNamePattern = Regex("""Streaming_History_(Audio|Video)_.*\.json""", RegexOption.IGNORE_CASE)
    private val fingerprints = ImportFingerprintStore(context)

    suspend fun clearFingerprints() = fingerprints.clear()

    suspend fun importFromTree(treeUri: Uri, onProgress: (ImportProgress) -> Unit): ImportResult {
        val root = DocumentFile.fromTreeUri(context, treeUri) ?: throw NoHistoryFilesException()
        val files = collectFiles(root, depth = 0).sortedBy { it.name }
        if (files.isEmpty()) throw NoHistoryFilesException()

        val known = fingerprints.all()
        val counter = Counter(bytesTotal = files.sumOf { it.length() })
        for (file in files) {
            val name = file.name ?: continue
            val fingerprint = runCatching { fingerprintOf(file, name) }.getOrNull()
            if (fingerprint != null && fingerprint in known) {
                counter.filesSkipped++
                counter.bytesRead += file.length()
                onProgress(counter.snapshot(name))
                continue
            }
            context.contentResolver.openInputStream(file.uri)?.use { input ->
                parse(CountingInputStream(input) { counter.bytesRead += it }, isVideo(name), name, counter, onProgress)
            }
            if (fingerprint != null) fingerprints.add(fingerprint)
        }
        return counter.result(files.size)
    }

    suspend fun importFromZip(zipUri: Uri, onProgress: (ImportProgress) -> Unit): ImportResult {
        val zipSize = querySize(zipUri)
        val known = fingerprints.all()
        val check = Counter(bytesTotal = zipSize, phase = ImportPhase.CHECKING)
        val entryPrints = ArrayList<String>()
        readZip(zipUri, check) { zip, name ->
            entryPrints += FingerprintBuilder(name).readAll(zip)
            onProgress(check.snapshot(name))
        }
        if (entryPrints.isEmpty()) throw NoHistoryFilesException()

        val counter = Counter(bytesTotal = zipSize)
        counter.filesSkipped = entryPrints.count { it in known }
        if (counter.filesSkipped == entryPrints.size) {
            counter.bytesRead = zipSize
            onProgress(counter.snapshot(null))
            return counter.result(entryPrints.size)
        }
        var index = 0
        readZip(zipUri, counter) { zip, name ->
            val fingerprint = entryPrints.getOrNull(index++)
            if (fingerprint == null || fingerprint !in known) {
                parse(NonClosingInputStream(zip), isVideo(name), name, counter, onProgress)
                if (fingerprint != null) fingerprints.add(fingerprint)
            }
        }
        return counter.result(entryPrints.size)
    }

    private suspend fun readZip(zipUri: Uri, counter: Counter, onEntry: suspend (ZipInputStream, String) -> Unit) {
        context.contentResolver.openInputStream(zipUri)?.use { raw ->
            val zip = ZipInputStream(CountingInputStream(raw) { counter.bytesRead += it })
            while (true) {
                val entry = zip.nextEntry ?: break
                val name = entry.name.substringAfterLast('/')
                if (!entry.isDirectory && fileNamePattern.matches(name)) onEntry(zip, name)
                zip.closeEntry()
            }
        }
    }

    /** フォルダ内のファイルは先頭と末尾だけを読む（ZIP の FingerprintBuilder と同じ値になる）。 */
    private fun fingerprintOf(file: DocumentFile, name: String): String {
        val size = file.length()
        val sample = FingerprintBuilder.SAMPLE_BYTES
        val head = context.contentResolver.openInputStream(file.uri)?.use { it.readUpTo(sample) } ?: ByteArray(0)
        val tailLen = minOf(size, sample.toLong()).toInt()
        val tail = runCatching {
            context.contentResolver.openFileDescriptor(file.uri, "r")?.use { pfd ->
                FileInputStream(pfd.fileDescriptor).use { input ->
                    input.channel.position(size - tailLen)
                    input.readUpTo(tailLen)
                }
            }
        }.getOrNull() ?: context.contentResolver.openInputStream(file.uri)?.use { input ->
            input.skipFully(size - tailLen)
            input.readUpTo(tailLen)
        } ?: ByteArray(0)
        return FingerprintBuilder.fingerprintOf(name, size, head, tail)
    }

    private fun collectFiles(dir: DocumentFile, depth: Int): List<DocumentFile> {
        if (depth > 3) return emptyList()
        return dir.listFiles().flatMap { child ->
            when {
                child.isDirectory -> collectFiles(child, depth + 1)
                child.name?.let(fileNamePattern::matches) == true -> listOf(child)
                else -> emptyList()
            }
        }
    }

    private fun querySize(uri: Uri): Long =
        context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else -1L
        } ?: -1L

    private fun isVideo(name: String) = name.contains("_Video_", ignoreCase = true)

    private suspend fun parse(
        input: InputStream,
        isVideo: Boolean,
        fileName: String,
        counter: Counter,
        onProgress: (ImportProgress) -> Unit,
    ) {
        val batch = ArrayList<PlayEntity>(BATCH_SIZE)
        suspend fun flush() {
            if (batch.isEmpty()) return
            val ids = dao.insertAll(batch)
            counter.rowsValid += batch.size
            ids.forEachIndexed { i, id ->
                if (id != -1L) counter.inserted(batch[i].ts)
            }
            batch.clear()
            onProgress(counter.snapshot(fileName))
        }

        JsonReader(InputStreamReader(input, Charsets.UTF_8)).use { reader ->
            reader.beginArray()
            while (reader.hasNext()) {
                currentCoroutineContext().ensureActive()
                counter.rowsRead++
                if (reader.peek() == JsonToken.BEGIN_OBJECT) readRecord(reader, isVideo)?.let(batch::add) else reader.skipValue()
                if (batch.size >= BATCH_SIZE) flush()
            }
            reader.endArray()
        }
        flush()
        onProgress(counter.snapshot(fileName))
    }

    private fun readRecord(reader: JsonReader, isVideo: Boolean): PlayEntity? {
        var ts: String? = null
        var msPlayed = 0L
        var platform: String? = null
        var country: String? = null
        var trackName: String? = null
        var artistName: String? = null
        var albumName: String? = null
        var trackUri: String? = null
        var episodeName: String? = null
        var showName: String? = null
        var episodeUri: String? = null
        var audiobookTitle: String? = null
        var audiobookUri: String? = null
        var chapterUri: String? = null
        var chapterTitle: String? = null
        var reasonStart: String? = null
        var reasonEnd: String? = null
        var shuffle: Boolean? = null
        var skipped: Boolean? = null
        var offline: Boolean? = null
        var incognito: Boolean? = null

        reader.beginObject()
        while (reader.hasNext()) {
            when (reader.nextName()) {
                "ts" -> ts = reader.stringOrNull()
                "ms_played" -> msPlayed = (reader.longOrNull() ?: 0L).coerceIn(0L, MAX_MS_PLAYED)
                "platform" -> platform = reader.stringOrNull()
                "conn_country" -> country = reader.stringOrNull()
                "master_metadata_track_name" -> trackName = reader.stringOrNull()
                "master_metadata_album_artist_name" -> artistName = reader.stringOrNull()
                "master_metadata_album_album_name" -> albumName = reader.stringOrNull()
                "spotify_track_uri" -> trackUri = reader.stringOrNull()
                "episode_name" -> episodeName = reader.stringOrNull()
                "episode_show_name" -> showName = reader.stringOrNull()
                "spotify_episode_uri" -> episodeUri = reader.stringOrNull()
                "audiobook_title" -> audiobookTitle = reader.stringOrNull()
                "audiobook_uri" -> audiobookUri = reader.stringOrNull()
                "audiobook_chapter_uri" -> chapterUri = reader.stringOrNull()
                "audiobook_chapter_title" -> chapterTitle = reader.stringOrNull()
                "reason_start" -> reasonStart = reader.stringOrNull()
                "reason_end" -> reasonEnd = reader.stringOrNull()
                "shuffle" -> shuffle = reader.boolOrNull()
                "skipped" -> skipped = reader.boolOrNull()
                "offline" -> offline = reader.boolOrNull()
                "incognito_mode" -> incognito = reader.boolOrNull()
                else -> reader.skipValue()
            }
        }
        reader.endObject()

        val epochMs = ts?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() } ?: return null
        val kind: Int
        val contentUri: String
        when {
            trackUri != null -> { kind = PlayKind.TRACK; contentUri = trackUri }
            episodeUri != null -> { kind = PlayKind.EPISODE; contentUri = episodeUri }
            chapterUri != null || audiobookUri != null -> {
                kind = PlayKind.AUDIOBOOK
                contentUri = chapterUri ?: audiobookUri!!
                episodeUri = chapterUri
                episodeName = chapterTitle
                showName = audiobookTitle
            }
            else -> return null
        }
        val rawPlatform = platform ?: "unknown"
        return PlayEntity(
            ts = epochMs,
            msPlayed = msPlayed,
            kind = kind,
            contentUri = contentUri,
            trackUri = trackUri,
            trackName = trackName,
            artistName = artistName,
            albumName = albumName,
            episodeUri = episodeUri,
            episodeName = episodeName,
            showName = showName,
            platform = rawPlatform,
            device = PlatformNormalizer.normalize(rawPlatform),
            country = country,
            reasonStart = reasonStart,
            reasonEnd = reasonEnd,
            shuffle = shuffle,
            skipped = skipped,
            offline = offline,
            incognito = incognito,
            isVideo = isVideo,
            source = PlaySource.IMPORT,
        )
    }

    private class Counter(val bytesTotal: Long, val phase: ImportPhase = ImportPhase.IMPORTING) {
        var bytesRead = 0L
        var rowsRead = 0
        var rowsValid = 0
        var rowsInserted = 0
        var filesSkipped = 0
        var minTs: Long? = null
        var maxTs: Long? = null

        fun inserted(ts: Long) {
            rowsInserted++
            if (minTs == null || ts < minTs!!) minTs = ts
            if (maxTs == null || ts > maxTs!!) maxTs = ts
        }

        fun snapshot(file: String?) =
            ImportProgress(bytesRead, bytesTotal, rowsRead, rowsInserted, file, phase, filesSkipped)

        fun result(files: Int) = ImportResult(
            files = files,
            rowsRead = rowsRead,
            rowsInserted = rowsInserted,
            rowsExisting = rowsValid - rowsInserted,
            filesSkipped = filesSkipped,
            insertedFrom = minTs,
            insertedTo = maxTs,
        )
    }

    private class CountingInputStream(input: InputStream, private val onRead: (Long) -> Unit) : FilterInputStream(input) {
        override fun read(): Int = super.read().also { if (it >= 0) onRead(1) }
        override fun read(b: ByteArray, off: Int, len: Int): Int =
            super.read(b, off, len).also { if (it > 0) onRead(it.toLong()) }
    }

    private class NonClosingInputStream(input: InputStream) : FilterInputStream(input) {
        override fun close() = Unit
    }

    private fun InputStream.readUpTo(n: Int): ByteArray {
        val out = ByteArray(n)
        var read = 0
        while (read < n) {
            val r = read(out, read, n - read)
            if (r < 0) break
            read += r
        }
        return if (read == n) out else out.copyOf(read)
    }

    private fun InputStream.skipFully(n: Long) {
        var left = n
        while (left > 0) {
            val skipped = skip(left)
            if (skipped <= 0) {
                if (read() < 0) return
                left--
            } else {
                left -= skipped
            }
        }
    }

    private fun JsonReader.stringOrNull(): String? = when (peek()) {
        JsonToken.NULL -> { nextNull(); null }
        JsonToken.STRING, JsonToken.NUMBER -> nextString().take(MAX_TEXT_CHARS)
        else -> { skipValue(); null }
    }

    private fun JsonReader.longOrNull(): Long? = when (peek()) {
        JsonToken.NULL -> { nextNull(); null }
        JsonToken.NUMBER, JsonToken.STRING -> nextString().let { it.toLongOrNull() ?: it.toDoubleOrNull()?.toLong() }
        else -> { skipValue(); null }
    }

    private fun JsonReader.boolOrNull(): Boolean? = when (peek()) {
        JsonToken.NULL -> { nextNull(); null }
        JsonToken.BOOLEAN -> nextBoolean()
        else -> { skipValue(); null }
    }

    companion object {
        private const val BATCH_SIZE = 2000
        private const val MAX_TEXT_CHARS = 2_000
        private const val MAX_MS_PLAYED = 7L * 24 * 60 * 60 * 1000
    }
}
