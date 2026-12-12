package studio.novacraft.seekershield

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import studio.novacraft.seekershield.data.CoinGeckoClient
import studio.novacraft.seekershield.data.SolanaRpcClient
import studio.novacraft.seekershield.domain.SolanaPresets
import studio.novacraft.seekershield.domain.TokenRiskEngine

class TelemetryIntegrityTest {
    private val mint = SolanaPresets.featured.first().mint
    private val account = mintAccount(supply = "10000000000000000000")
    private fun market(body: String) = CoinGeckoClient.parseOnchainTokenResponse(mint, body, "fixture", 42)

    @Test fun lastRawUnitDecidesEachConcentrationBandBeforeDisplayRounding() {
        fun band(amount: Long): String {
            val largest = holders(amount.toString())
            val telemetry = SolanaRpcClient.parseTelemetry(mint, account, largest, "fixture")!!
            return TokenRiskEngine.evaluate(mint, null, telemetry).flags.single { it.id.startsWith("TOP10_") }.id
        }
        val bands = listOf("TOP10_HEALTHY", "TOP10_MODERATE", "TOP10_HIGH", "TOP10_EXTREME")
        for ((index, pct) in listOf(30, 50, 80).withIndex()) {
            val cutoff = pct * 100_000_000_000_000_000L
            assertEquals(bands[index], band(cutoff - 1))
            assertEquals(bands[index + 1], band(cutoff))
            assertEquals(bands[index + 1], band(cutoff + 1))
        }
    }

    @Test fun uninitializedMintIsNotProofOfRevokedAuthorities() {
        account.getJSONObject("result").getJSONObject("value").getJSONObject("data")
            .getJSONObject("parsed").getJSONObject("info").put("isInitialized", false)
        assertNull(SolanaRpcClient.parseTelemetry(mint, account, null, "fixture"))
    }

    @Test fun whitespaceCannotHideADuplicateHolder() {
        val holders = JSONObject("""{"result":{"value":[
            {"amount":"3000000000000000000","address":"$mint"},
            {"amount":"3000000000000000000","address":" $mint "}]}}""")
        val telemetry = SolanaRpcClient.parseTelemetry(mint, account, holders, "fixture")!!
        assertNull(telemetry.top10HolderPct)
        assertNull(telemetry.top1HolderPct)
        assertEquals(0, telemetry.largestAccountsCount)
    }

    @Test fun explicitInvalidTokenIdCannotBecomeAnAnonymousQuote() {
        for (bad in listOf(42, "", "  ", "null")) {
            val data = JSONObject().put("id", bad).put("attributes", JSONObject().put("price_usd", 10))
            assertNull(market(JSONObject().put("data", data).toString()))
        }
    }

    @Test fun nonemptyErrorsOverridePartialDataButAnEmptyListIsHarmless() {
        val data = """{"attributes":{"price_usd":"1.0"}}"""
        assertNull(market("""{"errors":[{"status":"429"}],"data":$data}"""))
        assertEquals(1.0, market("""{"errors":[],"data":$data}""")!!.priceUsd!!, 0.0)
    }

    @Test fun explicitMissingPoolRelationCannotImportAnUnrelatedReserve() {
        val quote = market("""
            {"data":{"id":"solana_$mint","type":"token","attributes":{"price_usd":"0.1"},
              "relationships":{"top_pools":{"data":null}}},
              "included":[{"id":"another","type":"pool","attributes":{"reserve_in_usd":999999}}]}
        """)!!
        assertEquals(0.1, quote.priceUsd!!, 0.0)
        assertNull(quote.liquidityUsd)
    }
}
