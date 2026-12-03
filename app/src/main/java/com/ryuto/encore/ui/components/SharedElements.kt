package com.ryuto.encore.ui.components

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier

/** NavHost 全体を包む SharedTransitionLayout のスコープ。画面関数の引数を増やさずに共有要素遷移を使うため。 */
@OptIn(ExperimentalSharedTransitionApi::class)
val LocalSharedTransitionScope = compositionLocalOf<SharedTransitionScope?> { null }

val LocalNavAnimatedScope = compositionLocalOf<AnimatedVisibilityScope?> { null }

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.sharedArtwork(key: String?, settleFast: Boolean = true): Modifier {
    if (key == null) return this
    val transitionScope = LocalSharedTransitionScope.current ?: return this
    val animatedScope = LocalNavAnimatedScope.current ?: return this
    // 動きの長さは「着く側」の指定が使われる。一覧へ戻るときは画面のスライドが先に見えなくなるので、
    // ジャケットも短い時間で着地させ、一覧の上を漂って二重に見えないようにする
    val boundsTransform = remember(settleFast) {
        val duration = if (settleFast) SETTLE_MS else EncoreMotion.NAV_MS
        BoundsTransform { _, _ -> tween(duration, easing = EncoreMotion.IosEasing) }
    }
    return with(transitionScope) {
        this@sharedArtwork.sharedElement(
            sharedContentState = rememberSharedContentState(key),
            animatedVisibilityScope = animatedScope,
            boundsTransform = boundsTransform,
        )
    }
}

private const val SETTLE_MS = 240

/** 遷移先が詳細の読み込みを待たずに同じ画像を出せるよう、遷移元で表示していた画像 URL を共有要素キーごとに覚えておく。 */
object SharedArtworkImages {
    private val urls = object : LinkedHashMap<String, String>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?) = size > 300
    }

    @Synchronized
    fun put(key: String, url: String) {
        urls[key] = url
    }

    @Synchronized
    operator fun get(key: String?): String? = key?.let { urls[it] }
}
