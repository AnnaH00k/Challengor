package tech.hookin.challengor.data.sync.cloud

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import tech.hookin.challengor.data.sync.SyncException
import tech.hookin.challengor.data.sync.auth.TokenSource

/** One request a [MockCloud] saw, with its body read. */
class SeenRequest(val data: HttpRequestData, val body: ByteArray) {
    val method get() = data.method.value
    val path get() = data.url.encodedPath
    fun param(name: String) = data.url.parameters[name]
    val auth get() = data.headers[HttpHeaders.Authorization]
    override fun toString() = "$method ${data.url}"
}

/** A mock cloud: [handle] answers each request; all requests are kept in [requests]. */
class MockCloud(
    private val handle: suspend MockRequestHandleScope.(SeenRequest) -> HttpResponseData,
) {
    val requests = mutableListOf<SeenRequest>()

    val client = HttpClient(
        MockEngine { data ->
            val seen = SeenRequest(data, data.body.toByteArray())
            requests += seen
            handle(seen)
        },
    ) { cloudDefaults() }

    fun http(tokens: TokenSource = FakeTokens()) = CloudHttp(client, tokens)
}

fun MockRequestHandleScope.json(text: String, status: HttpStatusCode = HttpStatusCode.OK, vararg extra: Pair<String, String>) =
    respond(
        text,
        status,
        headersOf(*(listOf(HttpHeaders.ContentType to listOf("application/json")) + extra.map { it.first to listOf(it.second) }).toTypedArray()),
    )

fun MockRequestHandleScope.status(code: Int, vararg headers: Pair<String, String>) =
    respond("", HttpStatusCode.fromValue(code), headersOf(*headers.map { it.first to listOf(it.second) }.toTypedArray()))

/** Hands out "token-1", then "token-2" after a refresh, and so on. */
class FakeTokens(private val canRefresh: Boolean = true) : TokenSource {
    var refreshes = 0
        private set
    private var current = 1

    override suspend fun accessToken(): String = "token-$current"

    override suspend fun refresh(rejected: String): String {
        if (!canRefresh) throw SyncException.AuthExpired()
        refreshes++
        current++
        return "token-$current"
    }
}
