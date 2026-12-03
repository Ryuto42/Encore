package com.ryuto.encore.data.importer

import android.content.Context
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import java.io.InputStream
import java.security.MessageDigest

private val Context.importFingerprintStore by preferencesDataStore(
    name = "import_fingerprints",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

/** 取り込み済みファイルの指紋（名前＋サイズ＋先頭/末尾のハッシュ）。同じファイルはパースせずにスキップする。 */
class ImportFingerprintStore(context: Context) {
    private val dataStore = context.applicationContext.importFingerprintStore
    private val key = stringSetPreferencesKey("fingerprints")

    suspend fun all(): Set<String> = dataStore.data.first()[key].orEmpty()

    suspend fun add(fingerprint: String) = dataStore.edit { it[key] = it[key].orEmpty() + fingerprint }

    suspend fun clear() = dataStore.edit { it.remove(key) }
}

internal class FingerprintBuilder(private val name: String) {
    private val head = ByteArray(SAMPLE_BYTES)
    private var headLen = 0
    private val tail = ByteArray(SAMPLE_BYTES)
    private var tailPos = 0
    private var size = 0L

    fun update(buffer: ByteArray, len: Int) {
        if (headLen < SAMPLE_BYTES) {
            val n = minOf(len, SAMPLE_BYTES - headLen)
            System.arraycopy(buffer, 0, head, headLen, n)
            headLen += n
        }
        for (i in 0 until len) {
            tail[tailPos] = buffer[i]
            tailPos = (tailPos + 1) % SAMPLE_BYTES
        }
        size += len
    }

    fun readAll(input: InputStream): String {
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            update(buffer, n)
        }
        return build()
    }

    fun build(): String {
        val tailLen = minOf(size, SAMPLE_BYTES.toLong()).toInt()
        val ordered = ByteArray(tailLen)
        val start = if (size >= SAMPLE_BYTES) tailPos else 0
        for (i in 0 until tailLen) ordered[i] = tail[(start + i) % SAMPLE_BYTES]
        return fingerprintOf(name, size, head.copyOf(headLen), ordered)
    }

    companion object {
        const val SAMPLE_BYTES = 8 * 1024

        fun fingerprintOf(name: String, size: Long, head: ByteArray, tail: ByteArray): String {
            val digest = MessageDigest.getInstance("SHA-256")
            digest.update(head)
            digest.update(tail)
            val hash = digest.digest().joinToString("") { "%02x".format(it) }
            return "$name|$size|$hash"
        }
    }
}
