package studio.novacraft.seekershield

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import studio.novacraft.seekershield.data.CoinGeckoClient
import studio.novacraft.seekershield.data.SolanaRpcClient
import studio.novacraft.seekershield.domain.SolanaPresets
import java.net.SocketTimeoutException

class ClientFallbackTest {
    private val mint = SolanaPresets.featured.first().mint
    private val quote = """{"data":{"attributes":{"price_usd":"0.25"}}}"""
    private val calls = mutableListOf<Request>()
    private val rpc = listOf("https://a.test", "https://b.test")

    // Application interceptor never calls proceed(): no DNS, sockets, server, sleeps or API keys.
    private fun offline(reply: (Request) -> Response) = OkHttpClient.Builder()
        .addInterceptor { chain ->
            val request = chain.request()
            calls += request
            reply(request)
        }.build()

    private fun Request.response(body: String, code: Int = 200) = Response.Builder()
        .request(this).code(code).message("fixture").protocol(Protocol.HTTP_1_1)
        .body(body.toResponseBody()).build()

    private fun Request.rpcMethod(): String {
        val buffer = Buffer()
        body!!.writeTo(buffer)
        val payload = JSONObject(buffer.readUtf8())
        assertEquals(mint, payload.getJSONArray("params").getString(0))
        return payload.getString("method")
    }

    @Test
    fun timeoutOnProFallsBackWithoutForwardingTheKey() = runBlocking {
        val client = CoinGeckoClient(offline { request ->
            if (calls.size == 1) throw SocketTimeoutException()
            request.response(quote)
        })
        val result = client.fetchSolanaToken(mint, " demo ")!!
        assertEquals("CoinGecko / GeckoTerminal", result.sourceLabel)
        assertEquals(listOf("pro-api.coingecko.com", "api.geckoterminal.com"), calls.map { it.url.host })
        assertEquals("demo", calls.first().header("x-cg-pro-api-key"))
        assertNull(calls.last().header("x-cg-pro-api-key"))
    }

    @Test
    fun successfulProQuoteNeedsNoFallback() = runBlocking {
        val snapshot = CoinGeckoClient(offline { it.response(quote) }).fetchSolanaToken(mint, "demo")!!
        assertEquals("CoinGecko Pro Onchain", snapshot.sourceLabel)
        assertEquals(mint, calls.single().url.pathSegments.last())
    }

    @Test
    fun publicFailureWithBlankKeyStopsAfterOneAttempt() = runBlocking {
        val client = CoinGeckoClient(offline { it.response(quote, 429) })
        assertNull(client.fetchSolanaToken(mint, "  "))
        assertEquals("api.geckoterminal.com", calls.single().url.host)
        assertNull(calls.single().header("x-cg-pro-api-key"))
    }

    @Test
    fun malformedEmptyAndUnusableProResponsesReachThePublicClient() = runBlocking {
        for (bad in listOf("", "{", "{}", """{"data":{"attributes":{"price_usd":"NaN"}}}""")) {
            calls.clear()
            val client = CoinGeckoClient(offline { it.response(if (calls.size == 1) bad else quote) })
            assertEquals(0.25, client.fetchSolanaToken(mint, "demo")!!.priceUsd!!, 0.0)
            assertEquals(2, calls.size)
        }
    }

    @Test
    fun cancellationDoesNotStartAFallbackRequest() {
        val http = offline { throw CancellationException("cancelled") }
        assertThrows(CancellationException::class.java) {
            runBlocking { CoinGeckoClient(http).fetchSolanaToken(mint, "demo") }
        }
        assertEquals(1, calls.size)
        calls.clear()
        assertThrows(CancellationException::class.java) {
            runBlocking { SolanaRpcClient(http, rpc).fetchMintTelemetry(mint) }
        }
        assertEquals(1, calls.size)
    }

    @Test
    fun rpcErrorSkipsHolderCallAndDuplicateEndpoints() = runBlocking {
        val client = SolanaRpcClient(offline { request ->
            when {
                request.url.host == "a.test" -> request.response("""{"error":{"code":-1}}""")
                request.rpcMethod() == "getAccountInfo" -> request.response(mintAccount().toString())
                else -> request.response(holders("500").toString())
            }
        }, rpc)
        val telemetry = client.fetchMintTelemetry(mint, " https://a.test ")!!
        assertEquals(rpc.last(), telemetry.rpcEndpointUsed)
        assertEquals(50.0, telemetry.top10HolderPct!!, 0.0)
        assertEquals(listOf("getAccountInfo", "getAccountInfo", "getTokenLargestAccounts"), calls.map { it.rpcMethod() })
    }

    @Test
    fun missingHoldersKeepVerifiedAuthoritiesWhenAllAlternativesFail() = runBlocking {
        val http = offline { request ->
            when {
                request.url.host == "b.test" -> request.response("", 503)
                request.rpcMethod() == "getAccountInfo" -> request.response(mintAccount().toString())
                else -> throw SocketTimeoutException()
            }
        }
        val telemetry = SolanaRpcClient(http, rpc).fetchMintTelemetry(mint)!!
        assertEquals("issuer", telemetry.freezeAuthority)
        assertEquals(rpc.first(), telemetry.rpcEndpointUsed)
        assertNull(telemetry.top10HolderPct)
        assertEquals(3, calls.size)
    }

    @Test
    fun completePairFromBackupWinsWithoutMixingSupplyAcrossNodes() = runBlocking {
        val http = offline { request ->
            val first = request.url.host == "a.test"
            val json = when (request.rpcMethod()) {
                "getAccountInfo" -> mintAccount(supply = if (first) "1000" else "500")
                "getTokenLargestAccounts" -> if (first) holders() else holders("250")
                else -> error("Unexpected method")
            }
            request.response(json.toString())
        }
        val telemetry = SolanaRpcClient(http, rpc).fetchMintTelemetry(mint)!!
        assertEquals("500", telemetry.supplyRaw)
        assertEquals(50.0, telemetry.top10HolderPct!!, 0.0)
        assertEquals(rpc.last(), telemetry.rpcEndpointUsed)
        assertEquals(4, calls.size)
    }

    @Test
    fun exhaustedRpcEndpointsReturnUnknownInsteadOfInventingMint() = runBlocking {
        val client = SolanaRpcClient(offline { it.response(if (calls.size == 1) "" else "{") }, rpc)
        assertNull(client.fetchMintTelemetry(mint, "invalid"))
        assertEquals(2, calls.size)
    }

    @Test
    fun emptySupplyNeedsNoHolderQuery() = runBlocking {
        val http = offline { it.response(mintAccount(supply = "0").toString()) }
        val account = SolanaRpcClient(http, rpc).fetchMintTelemetry(mint)!!
        assertNull(account.top10HolderPct)
        assertEquals("getAccountInfo", calls.single().rpcMethod())
    }
}
