package com.ryuto.encore.ui.detail

import com.ryuto.encore.i18n.tr
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ryuto.encore.data.db.EpisodeRow
import com.ryuto.encore.data.db.RankRow
import com.ryuto.encore.data.network.NetworkConsent
import com.ryuto.encore.data.spotify.MetadataRefresher
import com.ryuto.encore.data.spotify.RefreshResult
import com.ryuto.encore.domain.DataTime
import com.ryuto.encore.domain.RankingPeriod
import com.ryuto.encore.domain.detail.DetailHeader
import com.ryuto.encore.domain.detail.DetailRepository
import com.ryuto.encore.domain.detail.DetailSummary
import com.ryuto.encore.domain.detail.DetailTarget
import com.ryuto.encore.domain.detail.FirstListen
import com.ryuto.encore.domain.detail.MonthCount
import com.ryuto.encore.domain.detail.PeriodRank
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class DetailUiState(
    val header: DetailHeader? = null,
    val summary: DetailSummary? = null,
    val firstListen: FirstListen? = null,
    val ranks: Map<RankingPeriod, PeriodRank> = emptyMap(),
    val monthly: List<MonthCount>? = null,
    val hourly: List<Int>? = null,
    /** 曲：よく一緒に聴かれる曲／アーティスト：人気曲／アルバム：聴いた曲 */
    val tracks: List<RankRow>? = null,
    /** 曲：初めて聴いた頃によく聴いていた曲 */
    val around: List<RankRow>? = null,
    val albums: List<RankRow>? = null,
    val episodes: List<EpisodeRow>? = null,
    val imageRefreshing: Boolean = false,
    val imageMessage: String? = null,
)

class DetailViewModel(
    private val repository: DetailRepository,
    private val target: DetailTarget,
    private val refresher: MetadataRefresher,
    private val consent: NetworkConsent,
) : ViewModel() {

    private val _state = MutableStateFlow(DetailUiState())
    val state: StateFlow<DetailUiState> = _state.asStateFlow()

    init {
        load({ repository.header(target) }) { copy(header = it) }
        load({ repository.summary(target) }) { copy(summary = it) }
        load({
            repository.firstListen(target)?.also { listen ->
                if (target is DetailTarget.Track) {
                    load({ repository.aroundFirstListen(target.uri, listen.play.ts) }) { copy(around = it) }
                }
            }
        }) { copy(firstListen = it) }
        DetailRepository.RANK_PERIODS.forEach { period ->
            load({ repository.rank(target, period, DataTime.zoned()) }) { copy(ranks = ranks + (period to it)) }
        }
        load({ repository.monthly(target) }) { copy(monthly = it) }
        load({ repository.hourly(target) }) { copy(hourly = it) }
        when (target) {
            is DetailTarget.Track -> load({ repository.coListened(target.uri) }) { copy(tracks = it) }
            is DetailTarget.Artist -> {
                load({ repository.artistTracks(target.name) }) { copy(tracks = it) }
                load({ repository.artistAlbums(target.name) }) { copy(albums = it) }
            }
            is DetailTarget.Album -> load({ repository.albumTracks(target.artist, target.album) }) { copy(tracks = it) }
            is DetailTarget.Show -> load({ repository.showEpisodes(target.name) }) { copy(episodes = it) }
        }
    }

    fun refreshImage() {
        if (_state.value.imageRefreshing || target is DetailTarget.Show) return
        viewModelScope.launch {
            if (!consent.ensureAllowed(tr("画像の更新", "updating images"))) return@launch
            _state.update { it.copy(imageRefreshing = true, imageMessage = null) }
            val result = try {
                when (target) {
                    is DetailTarget.Track -> refresher.refreshTrack(target.uri)
                    is DetailTarget.Artist -> refresher.refreshArtist(target.name)
                    is DetailTarget.Album -> refresher.refreshAlbum(target.artist, target.album)
                    is DetailTarget.Show -> return@launch
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                RefreshResult.Failed(tr("更新に失敗しました: ${e.message ?: e::class.simpleName}", "Update failed: ${e.message ?: e::class.simpleName}"))
            }
            val header = runCatching { repository.header(target) }.getOrNull()
            _state.update {
                it.copy(
                    header = header ?: it.header,
                    imageRefreshing = false,
                    imageMessage = when (result) {
                        is RefreshResult.Updated -> tr("画像を更新しました（${sourceLabel(result.source)}）", "Image updated (${sourceLabel(result.source)})")
                        is RefreshResult.Failed -> result.message
                    },
                )
            }
        }
    }

    private fun sourceLabel(source: String) = when (source) {
        "spotify" -> "Spotify"
        "oembed" -> "Spotify oEmbed"
        "spotify-embed" -> tr("Spotify 公開ページ", "Spotify public page")
        "itunes" -> "iTunes"
        "deezer" -> "Deezer"
        else -> source
    }

    private fun <T> load(block: suspend () -> T, apply: DetailUiState.(T) -> DetailUiState) {
        viewModelScope.launch {
            val value = try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("DetailViewModel", "集計の読み込みに失敗しました", e)
                return@launch
            }
            _state.update { it.apply(value) }
        }
    }
}
