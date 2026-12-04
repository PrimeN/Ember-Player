package app.ember.tv.data

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Serialize sign-ins so concurrent 401 responses can share the renewed session. */
internal class OpenSubtitlesSession {
    private class Token(val credentials: String, val value: String)
    private val lock = Mutex()
    private var cached: Token? = null

    suspend fun <T> request(
        username: String, password: String, apiKey: String,
        login: suspend () -> String?,
        send: suspend (String?) -> T,
    ): T {
        val credentials = CachePolicy.digest(CachePolicy.digest(username) + CachePolicy.digest(password) + CachePolicy.digest(apiKey))
        suspend fun token(expired: Token? = null): Token? = lock.withLock {
            if (username.isBlank() || password.isBlank()) return@withLock null
            if (cached === expired || cached?.credentials != credentials) cached = null
            cached ?: login()?.takeIf { it.isNotBlank() }?.let { Token(credentials, it) }.also { cached = it }
        }
        val first = token()
        return try {
            send(first?.value)
        } catch (error: HttpException) {
            if (error.code != 401 || first == null) throw error
            val renewed = token(first)
            try {
                send(renewed?.value)
            } catch (retry: HttpException) {
                if (retry.code == 401) lock.withLock { if (cached === renewed) cached = null }
                throw retry
            }
        }
    }
}
