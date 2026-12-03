package com.ryuto.encore.domain

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * アプリの「今」。履歴はリアルタイムに増えないので、今日ではなく取り込んだ履歴の最後の再生日時を基準にする
 * （連続日数・今週／今月・◯年前の今日・ヒートマップ・期間比較など、すべて）。データが無いときだけ本当の今日を使う。
 */
object DataTime {
    private val lastTs = MutableStateFlow<Long?>(null)
    private val loaded = MutableStateFlow(false)

    val zone: ZoneId get() = ZoneId.systemDefault()

    val todayFlow: Flow<LocalDate> = lastTs.map { toInstant(it).atZone(zone).toLocalDate() }.distinctUntilChanged()

    internal fun update(latestPlayTs: Long?) {
        lastTs.value = latestPlayTs
        loaded.value = true
    }

    fun instantNow(): Instant = toInstant(lastTs.value)

    fun zonedNow(): ZonedDateTime = instantNow().atZone(zone)

    fun today(): LocalDate = zonedNow().toLocalDate()

    /** DB から最後の再生日時を読み終えるまで待ってから返す（起動直後の集計がずれないように）。 */
    suspend fun instant(): Instant {
        loaded.first { it }
        return instantNow()
    }

    suspend fun zoned(): ZonedDateTime = instant().atZone(zone)

    private fun toInstant(ts: Long?): Instant = ts?.let(Instant::ofEpochMilli) ?: Instant.now()
}
