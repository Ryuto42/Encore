package com.ryuto.encore.domain.insight

import com.ryuto.encore.data.db.ImageRef
import com.ryuto.encore.data.db.InsightCardEntity
import com.ryuto.encore.data.db.InsightDao
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

data class InsightCard(
    val entity: InsightCardEntity,
    val type: InsightType,
    val data: CardData,
) {
    val id: String get() = entity.id
}

data class CardImages(
    val tracks: Map<String, String> = emptyMap(),
    val artists: Map<String, String> = emptyMap(),
) {
    fun track(uri: String?): String? = uri?.let { tracks[it] }
    fun artist(name: String?): String? = name?.let { artists[it] }
}

val InsightCard.trackUris: List<String>
    get() = (listOf(data.trackUri) + data.rows.map { it.trackUri }).filterNotNull()

val InsightCard.artistNames: List<String>
    get() = (listOf(data.artistName) + data.rows.map { it.artistName }).filterNotNull()

fun InsightCardEntity.toCard(): InsightCard? {
    val type = InsightType.of(type) ?: return null
    val facts = decodeFacts(factsJson) ?: return null
    return InsightCard(this, type, facts.data)
}

class InsightRepository(private val dao: InsightDao) {

    val feed: Flow<List<InsightCard>> = dao.observeFeed().map { list -> list.mapNotNull { it.toCard() } }
    val saved: Flow<List<InsightCard>> = dao.observeSaved().map { list -> list.mapNotNull { it.toCard() } }
    val pinned: Flow<List<InsightCard>> = dao.observePinned().map { list -> list.mapNotNull { it.toCard() } }

    fun card(id: String): Flow<InsightCard?> = dao.observeCard(id).map { it?.toCard() }

    fun trackImages(uris: List<String>): Flow<Map<String, String>> =
        if (uris.isEmpty()) flowOf(emptyMap()) else dao.observeTrackImages(uris).map { it.toMap() }

    fun artistImages(names: List<String>): Flow<Map<String, String>> =
        if (names.isEmpty()) flowOf(emptyMap()) else dao.observeArtistImages(names).map { it.toMap() }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun images(cards: Flow<List<InsightCard>>): Flow<CardImages> = cards
        .map { list ->
            list.flatMap { it.trackUris }.distinct().take(MAX_KEYS) to list.flatMap { it.artistNames }.distinct().take(MAX_KEYS)
        }
        .distinctUntilChanged()
        .flatMapLatest { (uris, names) -> combine(trackImages(uris), artistImages(names)) { t, a -> CardImages(t, a) } }

    suspend fun setPinned(id: String, pinned: Boolean) {
        dao.setPinned(id, pinned, if (pinned) dao.maxPinnedOrder() + 1 else null)
    }

    suspend fun setSaved(id: String, saved: Boolean) = dao.setSaved(id, saved)

    suspend fun dismiss(id: String) = dao.dismiss(id)

    suspend fun undismiss(id: String) = dao.undismiss(id)

    private companion object {
        const val MAX_KEYS = 900
    }

    private fun List<ImageRef>.toMap(): Map<String, String> = associate { it.key to it.url }
}
