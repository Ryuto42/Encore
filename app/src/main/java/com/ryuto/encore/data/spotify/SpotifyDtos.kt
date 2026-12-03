package com.ryuto.encore.data.spotify

import com.ryuto.encore.data.network.httpsUrlOrNull
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class TokenResponse(
    @SerialName("access_token") val accessToken: String,
    @SerialName("expires_in") val expiresIn: Long,
)

@Serializable
data class ImageDto(val url: String, val width: Int? = null, val height: Int? = null)

@Serializable
data class SimpleArtistDto(val id: String? = null, val name: String, val uri: String? = null)

@Serializable
data class AlbumDto(
    val id: String? = null,
    val name: String,
    val uri: String? = null,
    val images: List<ImageDto> = emptyList(),
    @SerialName("release_date") val releaseDate: String? = null,
    val artists: List<SimpleArtistDto> = emptyList(),
)

@Serializable
data class TrackDto(
    val id: String? = null,
    val name: String,
    val uri: String,
    @SerialName("duration_ms") val durationMs: Long,
    val explicit: Boolean? = null,
    val album: AlbumDto? = null,
    val artists: List<SimpleArtistDto> = emptyList(),
)

@Serializable
data class ArtistDto(
    val id: String,
    val name: String,
    val uri: String? = null,
    val images: List<ImageDto> = emptyList(),
    val genres: List<String> = emptyList(),
)

@Serializable
data class PagingDto<T>(val items: List<T?> = emptyList(), val total: Int? = null)

@Serializable
data class SearchDto(
    val tracks: PagingDto<TrackDto>? = null,
    val artists: PagingDto<ArtistDto>? = null,
    val albums: PagingDto<AlbumDto>? = null,
)

@Serializable
data class ErrorBodyDto(val error: ErrorDto? = null)

@Serializable
data class ErrorDto(val status: Int? = null, val message: String? = null, val reason: String? = null)

internal fun List<ImageDto>.largestUrl(): String? =
    mapNotNull { image -> httpsUrlOrNull(image.url)?.let { it to (image.width ?: 0) } }.maxByOrNull { it.second }?.first
