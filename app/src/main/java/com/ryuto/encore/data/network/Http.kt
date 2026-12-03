package com.ryuto.encore.data.network

import okhttp3.OkHttpClient
import com.ryuto.encore.i18n.tr
import okhttp3.ResponseBody
import java.io.IOException
import java.util.concurrent.TimeUnit

fun encoreHttpClient(): OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(15, TimeUnit.SECONDS)
    .readTimeout(20, TimeUnit.SECONDS)
    .writeTimeout(20, TimeUnit.SECONDS)
    .callTimeout(45, TimeUnit.SECONDS)
    .build()

private const val MAX_RESPONSE_BYTES = 4L * 1024 * 1024

fun ResponseBody.stringWithLimit(maxBytes: Long = MAX_RESPONSE_BYTES): String {
    val source = source()
    if (source.request(maxBytes + 1)) throw IOException(tr("応答が大きすぎます", "The response is too large"))
    return source.buffer.readString(contentType()?.charset() ?: Charsets.UTF_8)
}

/** 外部の応答や復元ファイル由来の画像 URL は https のものだけ使う。 */
fun httpsUrlOrNull(url: String?): String? =
    url?.trim()?.takeIf { it.startsWith("https://", ignoreCase = true) && it.length <= 2048 }
