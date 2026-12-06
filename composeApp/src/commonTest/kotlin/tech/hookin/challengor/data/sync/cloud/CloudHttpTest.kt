package tech.hookin.challengor.data.sync.cloud

import io.ktor.client.request.url
import io.ktor.http.HttpStatusCode
import kotlinx.io.IOException
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import tech.hookin.challengor.data.sync.SyncException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class CloudHttpTest {
    private val target = "https://example.test/item"

    @Test
    fun a401RefreshesTheTokenOnceAndTriesAgain() = runTest {
        val cloud = MockCloud { request -> if (request.auth == "Bearer token-1") status(401) else json("{}") }
        val tokens = FakeTokens()
        val response = cloud.http(tokens).send { url(target) }
        assertEquals(200, response.status.value)
        assertEquals(1, tokens.refreshes)
        assertEquals(listOf("Bearer token-1", "Bearer token-2"), cloud.requests.map { it.auth })
    }

    @Test
    fun a401AfterTheRefreshMeansTheLoginRanOut() = runTest {
        val cloud = MockCloud { status(401) }
        val tokens = FakeTokens()
        assertFailsWith<SyncException.AuthExpired> { cloud.http(tokens).send { url(target) } }
        assertEquals(1, tokens.refreshes)
        assertEquals(2, cloud.requests.size)
    }

    @Test
    fun a403IsNoPermission() = runTest {
        val cloud = MockCloud { json("""{"error":{"code":"accessDenied"}}""", HttpStatusCode.Forbidden) }
        assertFailsWith<SyncException.NoPermission> { cloud.http().send { url(target) } }
        assertEquals(1, cloud.requests.size)
    }

    @Test
    fun googleRateLimitsAs403AreRetried() = runTest {
        var calls = 0
        val cloud = MockCloud {
            if (++calls == 1) json("""{"error":{"errors":[{"reason":"userRateLimitExceeded"}]}}""", HttpStatusCode.Forbidden)
            else json("{}")
        }
        assertEquals(200, cloud.http().send { url(target) }.status.value)
        assertEquals(2, cloud.requests.size)
    }

    @Test
    fun a429WaitsForRetryAfterAndTriesAgain() = runTest {
        var calls = 0
        val cloud = MockCloud { if (++calls == 1) status(429, "Retry-After" to "7") else json("{}") }
        val start = currentTime
        assertEquals(200, cloud.http().send { url(target) }.status.value)
        assertEquals(7_000, currentTime - start)
        assertEquals(2, cloud.requests.size)
    }

    @Test
    fun serverErrorsBackOffAndGiveUpAfterFiveTries() = runTest {
        val cloud = MockCloud { status(503) }
        val start = currentTime
        assertFailsWith<SyncException.Other> { cloud.http().send { url(target) } }
        assertEquals(5, cloud.requests.size)
        // 1 + 2 + 4 + 8 seconds between the five tries.
        assertEquals(15_000, currentTime - start)
    }

    @Test
    fun noConnectionIsOffline() = runTest {
        val cloud = MockCloud { throw IOException("no network") }
        assertFailsWith<SyncException.Offline> { cloud.http().send { url(target) } }
    }

    @Test
    fun retryAfterIsCapped() {
        assertEquals(120_000, CloudHttp.retryDelayMillis("3600", 1))
        assertEquals(1_000, CloudHttp.retryDelayMillis(null, 1))
        assertEquals(4_000, CloudHttp.retryDelayMillis("soon", 3))
    }
}
