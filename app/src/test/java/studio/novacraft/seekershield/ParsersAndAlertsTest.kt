package studio.novacraft.seekershield

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import studio.novacraft.seekershield.data.CoinGeckoClient
import studio.novacraft.seekershield.data.SolanaRpcClient
import studio.novacraft.seekershield.domain.AlertCondition
import studio.novacraft.seekershield.domain.PriceAlertEvaluator
import studio.novacraft.seekershield.domain.PriceAlertRule

class ParsersAndAlertsTest {
    @Test
    fun parsesCoinGeckoOnchainJsonAndIncludedPool() {
        val json = """
        {
          "data": {
            "id": "solana_JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN",
            "attributes": {
              "symbol": "JUP",
              "name": "Jupiter",
              "price_usd": "0.205",
              "total_reserve_in_usd": "14500000.5",
              "fdv_usd": "2050000000",
              "volume_usd": { "h24": "9100000" }
            }
          },
          "included": [
            {
              "type": "pool",
              "attributes": {
                "address": "PoolAddr123",
                "reserve_in_usd": "8000000",
                "price_change_percentage": { "h24": "-5.82" }
              },
              "relationships": { "dex": { "data": { "id": "orca" } } }
            }
          ]
        }
        """.trimIndent()

        val snap = CoinGeckoClient.parseOnchainTokenResponse(
            "JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN",
            json,
            "CoinGecko",
            nowMs = 42L
        )
        assertNotNull(snap)
        assertEquals("JUP", snap!!.symbol)
        assertEquals(0.205, snap.priceUsd!!, 1e-6)
        assertEquals(14500000.5, snap.liquidityUsd!!, 1e-3)
        assertEquals(-5.82, snap.priceChange24hPct!!, 1e-4)
        assertEquals("orca", snap.topPoolDex)
    }

    @Test
    fun computesExactTop10HolderConcentrationFromSolanaRpc() {
        val accResp = JSONObject("""
        {
          "result": {
            "value": {
              "owner": "TokenzQdBNbLqP5VEhdkAS6EPFLC1PHnBqCXEpPxuEb",
              "data": {
                "parsed": {
                  "info": {
                    "decimals": 6,
                    "supply": "1000000",
                    "mintAuthority": null,
                    "freezeAuthority": "FreezeAuthPubkey"
                  }
                }
              }
            }
          }
        }
        """)
        val largestResp = JSONObject("""
        {
          "result": {
            "value": [
              { "amount": "500000" },
              { "amount": "250000" },
              { "amount": "107024" }
            ]
          }
        }
        """)
        val tel = SolanaRpcClient.parseTelemetry("PYUSD", accResp, largestResp, "https://rpc.example")
        assertNotNull(tel)
        assertTrue(tel!!.isToken2022)
        assertNull(tel.mintAuthority)
        assertEquals("FreezeAuthPubkey", tel.freezeAuthority)
        assertEquals(85.7024, tel.top10HolderPct!!, 1e-4)
        assertEquals(50.0, tel.top1HolderPct!!, 1e-4)
    }

    @Test
    fun evaluatesAlertConditionsAndCooldown() {
        val snap = CoinGeckoClient.parseOnchainTokenResponse(
            "MINT",
            """{"data":{"attributes":{"symbol":"JUP","name":"Jupiter","price_usd":"0.25","total_reserve_in_usd":"40000"}}}""",
            "CG",
            nowMs = 1_000_000L
        )!!
        val above = PriceAlertRule("1", "MINT", "JUP", AlertCondition.PRICE_ABOVE, 0.24, true, 0L)
        assertTrue(PriceAlertEvaluator.shouldTrigger(above, snap, 1_000_000L))

        val cooled = above.copy(lastTriggeredAtMs = 999_000L)
        assertFalse(PriceAlertEvaluator.shouldTrigger(cooled, snap, 1_000_000L))

        val liqDrop = PriceAlertRule("2", "MINT", "JUP", AlertCondition.LIQUIDITY_BELOW, 50_000.0, true, 0L)
        assertTrue(PriceAlertEvaluator.shouldTrigger(liqDrop, snap, 1_000_000L))
    }
}
