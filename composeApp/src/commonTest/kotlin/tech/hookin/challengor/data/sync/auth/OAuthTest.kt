package tech.hookin.challengor.data.sync.auth

import kotlinx.coroutines.test.runTest
import tech.hookin.challengor.data.sync.SyncException
import tech.hookin.challengor.data.sync.cloud.MockCloud
import tech.hookin.challengor.data.sync.cloud.json
import tech.hookin.challengor.data.sync.cloud.status
import io.ktor.http.HttpStatusCode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OAuthTest {
    @Test
    fun challengeMatchesRfc7636AppendixB() {
        assertEquals(
            "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM",
            Pkce.challenge("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"),
        )
    }

    @Test
    fun verifiersAreLongRandomAndUrlSafe() {
        val a = Pkce.newVerifier()
        val b = Pkce.newVerifier()
        assertNotEquals(a, b)
        // RFC 7636: 43 to 128 characters of [A-Z a-z 0-9 - . _ ~].
        assertTrue(a.length in 43..128)
        assertTrue(a.all { it.isLetterOrDigit() || it in "-._~" })
    }

    @Test
    fun queriesRoundTrip() {
        val url = buildUrl("https://login.test/authorize", mapOf("redirect_uri" to "msauth://a.b/x+y=", "scope" to "a b"))
        assertEquals("msauth://a.b/x+y=", queryOf(url)["redirect_uri"])
        assertEquals("a b", queryOf(url)["scope"])
        assertEquals(mapOf("code" to "c1", "state" to "s1"), queryOf("app://cb?code=c1&state=s1#ignored"))
    }

    @Test
    fun codeFromChecksTheState() {
        assertEquals("c1", codeFrom(OAuthResponse("app://cb", mapOf("code" to "c1", "state" to "s1")), "s1"))
        assertFailsWith<SyncException.Other> { codeFrom(OAuthResponse("app://cb", mapOf("code" to "c1", "state" to "x")), "s1") }
        // The user said no.
        assertNull(codeFrom(OAuthResponse("app://cb", mapOf("error" to "access_denied", "state" to "s1")), "s1"))
    }

    @Test
    fun theCodeExchangeSendsTheVerifierAndNoSecret() = runTest {
        val cloud = MockCloud { json("""{"access_token":"a1","refresh_token":"r1","expires_in":3599}""") }
        val client = OAuthTokenClient(cloud.client, OAuthEndpoints("https://login.test/a", "https://login.test/t"), OAuthClient("id1", "app://cb"))
        val tokens = client.exchange("code1", "verifier1", "app://cb")
        assertEquals("a1", tokens.accessToken)
        assertEquals("r1", tokens.refreshToken)
        val form = parseQuery(cloud.requests.single().body.decodeToString())
        assertEquals("authorization_code", form["grant_type"])
        assertEquals("verifier1", form["code_verifier"])
        assertEquals("id1", form["client_id"])
        assertNull(form["client_secret"])
    }

    @Test
    fun aRefusedRefreshAsksForTheLoginAgain() = runTest {
        val cloud = MockCloud { json("""{"error":"invalid_grant"}""", HttpStatusCode.BadRequest) }
        val client = OAuthTokenClient(cloud.client, OAuthEndpoints("https://login.test/a", "https://login.test/t"), OAuthClient("id1", "app://cb"))
        assertFailsWith<SyncException.NoPermission> { client.refresh("r1") }
    }

    @Test
    fun aBusyLoginServerIsNotALogout() = runTest {
        val cloud = MockCloud { status(503) }
        val client = OAuthTokenClient(cloud.client, OAuthEndpoints("https://login.test/a", "https://login.test/t"), OAuthClient("id1", "app://cb"))
        assertFailsWith<SyncException.Other> { client.refresh("r1") }
    }

    @Test
    fun storedTokensAreRenewedBeforeTheyRunOut() = runTest {
        val secrets = MemorySecretStore()
        val store = TokenStore { secrets }
        var now = 0L
        var renewals = 0
        val source = StoredTokenSource(store, "acc", { now }) {
            renewals++
            CloudGrant("new$renewals", null, now + 3_600_000)
        }
        store.save("acc", StoredTokens("old", "r1", expiresAt = 3_600_000))
        assertEquals("old", source.accessToken())
        now = 3_590_000
        assertEquals("new1", source.accessToken())
        // The refresh token stays when the renewal sends none (Google).
        assertEquals("r1", store.load("acc")?.refreshToken)
        assertEquals("new2", source.refresh("new1"))
        assertEquals(2, renewals)
    }
}
