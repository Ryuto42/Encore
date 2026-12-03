package com.ryuto.encore.data.network

import kotlinx.coroutines.CompletableDeferred
import com.ryuto.encore.i18n.tr
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class NetworkConsent(private val policy: NetworkPolicy) {

    class Request(val purpose: String, internal val answer: CompletableDeferred<Boolean>)

    private val mutex = Mutex()
    private val _request = MutableStateFlow<Request?>(null)
    val request: StateFlow<Request?> = _request.asStateFlow()

    private val _notices = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val notices: SharedFlow<String> = _notices.asSharedFlow()

    suspend fun ensureAllowed(purpose: String): Boolean = when (policy.current()) {
        NetworkKind.UNMETERED -> true
        NetworkKind.OFFLINE -> {
            _notices.tryEmit(OFFLINE_MESSAGE)
            false
        }
        NetworkKind.METERED -> mutex.withLock {
            val request = Request(purpose, CompletableDeferred())
            _request.value = request
            try {
                request.answer.await()
            } finally {
                _request.compareAndSet(request, null)
            }
        }
    }

    fun answer(allowed: Boolean) {
        _request.value?.answer?.complete(allowed)
    }

    private companion object {
        val OFFLINE_MESSAGE get() = tr("オフラインです。インターネットに接続してからもう一度お試しください", "You're offline. Connect to the internet and try again.")
    }
}
