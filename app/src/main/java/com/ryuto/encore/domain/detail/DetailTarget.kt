package com.ryuto.encore.domain.detail

/** 詳細画面の対象。key は共有要素遷移や最近の検索の同一判定に使う安定キー。 */
sealed interface DetailTarget {
    val key: String

    data class Track(val uri: String) : DetailTarget {
        override val key get() = "track:$uri"
    }

    data class Artist(val name: String) : DetailTarget {
        override val key get() = "artist:$name"
    }

    data class Album(val artist: String, val album: String) : DetailTarget {
        override val key get() = "album:$artist\u0001$album"
    }

    data class Show(val name: String) : DetailTarget {
        override val key get() = "show:$name"
    }
}
