package com.ryuto.encore.data.network

import kotlinx.coroutines.CoroutineScope
import com.ryuto.encore.i18n.tr
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import okhttp3.Interceptor
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 画像のネットワーク取得の可否。Wi‑Fi なら読み込み、モバイル通信ではユーザーが許可したときだけ読み込む。
 * 許可は回線が変わるか、アプリがバックグラウンドに行くまで有効。
 */
class ImageNetworkGate(private val policy: NetworkPolicy, scope: CoroutineScope) {
    @Volatile
    private var sessionAllowed = false

    @Volatile
    private var bannerShown = false
    private val blocked = AtomicBoolean(false)

    private val _bannerVisible = MutableStateFlow(false)
    val bannerVisible: StateFlow<Boolean> = _bannerVisible.asStateFlow()

    private val _epoch = MutableStateFlow(0)
    val epoch: StateFlow<Int> = _epoch.asStateFlow()

    init {
        scope.launch {
            policy.kind.collect { kind ->
                revoke()
                if (kind == NetworkKind.UNMETERED) retryBlocked()
            }
        }
    }

    fun allowed(): Boolean = sessionAllowed || policy.isUnmetered()

    fun allowForSession() {
        if (policy.current() == NetworkKind.METERED) sessionAllowed = true
        _bannerVisible.value = false
        retryBlocked()
    }

    fun dismissBanner() {
        _bannerVisible.value = false
    }

    fun revoke() {
        sessionAllowed = false
        bannerShown = false
        _bannerVisible.value = false
    }

    val interceptor = Interceptor { chain ->
        if (!allowed()) {
            onBlocked()
            throw IOException(tr("Wi‑Fi に接続していないため画像を読み込みません", "Images are not loaded because you are not on Wi‑Fi"))
        }
        chain.proceed(chain.request())
    }

    private fun onBlocked() {
        blocked.set(true)
        if (!bannerShown && policy.current() == NetworkKind.METERED) {
            bannerShown = true
            _bannerVisible.value = true
        }
    }

    private fun retryBlocked() {
        if (blocked.getAndSet(false)) _epoch.update { it + 1 }
    }
}
