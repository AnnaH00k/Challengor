package tech.hookin.challengor.data.sync.cloud

import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.request
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.serialization.json.Json
import tech.hookin.challengor.data.sync.SyncException
import tech.hookin.challengor.data.sync.auth.TokenSource

/** This platform's HTTP client for the cloud APIs (OkHttp, Darwin, Java, fetch), set up with [cloudDefaults]. */
expect fun cloudHttpClient(): HttpClient

/** Shared setup of every cloud HTTP client, also used by the tests with a mock engine. */
fun HttpClientConfig<*>.cloudDefaults() {
    expectSuccess = false
    // Upload answers like Drive's "308 Resume Incomplete" must reach the code, not be followed.
    followRedirects = false
    install(ContentNegotiation) { json(CloudJson) }
    install(HttpTimeout) {
        connectTimeoutMillis = 20_000
        requestTimeoutMillis = 120_000
    }
}

/** Lenient JSON for the cloud APIs, which send many fields we don't read. */
val CloudJson = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
    encodeDefaults = true
}

/**
 * Sends cloud API requests and turns failures into [SyncException]s:
 * no connection → [SyncException.Offline]; 401 → renew the token once and try again, then
 * [SyncException.AuthExpired]; 403 → [SyncException.NoPermission] (rate limits excepted); 429 and 5xx →
 * wait (the server's Retry-After, else 1, 2, 4, 8 s) and try again a few times.
 * Other answers, including 404, are returned for the caller to read.
 */
class CloudHttp(
    val client: HttpClient,
    private val tokens: TokenSource,
    private val maxAttempts: Int = 5,
) {
    /** Sends the request that [setup] makes (called again for each try); [authorized] adds the access token. */
    suspend fun send(authorized: Boolean = true, setup: HttpRequestBuilder.() -> Unit): HttpResponse {
        var renewed = false
        var attempt = 1
        while (true) {
            val token = if (authorized) tokens.accessToken() else null
            val response = try {
                client.request {
                    // Not "setup()": inside this block that would call HttpRequestBuilder.build().
                    setup.invoke(this)
                    if (token != null) bearerAuth(token)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: SyncException) {
                throw e
            } catch (e: Exception) {
                throw SyncException.Offline(e)
            }
            val code = response.status.value
            when {
                code == 401 && token != null -> {
                    if (renewed) throw SyncException.AuthExpired()
                    renewed = true
                    tokens.refresh(token)
                }
                code == 403 && !response.isRateLimit() -> throw SyncException.NoPermission("The cloud refused access")
                code == 429 || code >= 500 || code == 403 -> {
                    if (attempt >= maxAttempts) throw SyncException.Other("The cloud is busy, trying again later")
                    delay(retryDelayMillis(response.headers[HttpHeaders.RetryAfter], attempt))
                    attempt++
                }
                else -> return response
            }
        }
    }

    /** Google sends rate limits as 403 with the reason in the body. */
    private suspend fun HttpResponse.isRateLimit(): Boolean {
        val text = runCatching { bodyAsText() }.getOrDefault("")
        return "rateLimitExceeded" in text || "userRateLimitExceeded" in text
    }

    companion object {
        /** Retry-After in seconds if given (at most 2 minutes), else 1, 2, 4, 8 … seconds. */
        fun retryDelayMillis(retryAfter: String?, attempt: Int): Long {
            retryAfter?.trim()?.toLongOrNull()?.let { return (it * 1000).coerceIn(0, 120_000) }
            return 1000L shl (attempt - 1).coerceAtMost(6)
        }
    }
}
