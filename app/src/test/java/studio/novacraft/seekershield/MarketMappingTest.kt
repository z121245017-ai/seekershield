package studio.novacraft.seekershield

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import studio.novacraft.seekershield.data.CoinGeckoClient

class MarketMappingTest {
    private fun parse(body: String) =
        CoinGeckoClient.parseOnchainTokenResponse("ABC", body, "fixture", nowMs = 123L)

    @Test
    fun malformedAndEmptyDataAreNotSnapshots() {
        for (body in listOf(
            "", " ", "{}", "[1]", """{"data":""", """{"data":null}""", """{"data":[]}""",
            """{"data":{"attributes":{}}}""", """{"data":{"attributes":{"name":"lonely"}}}"""
        )) assertNull(body, parse(body))
    }

    @Test
    fun handlesMixedNumericStringsAndJsonNumbers() {
        val snapshot = parse("""
            {"data":{"attributes":{
                "price_usd":"1.25e-12","total_reserve_in_usd":0,
                "price_change_percentage":{"h24":-5.5},"volume_usd":{"h24":" 150 "},
                "fdv_usd":"1234567890123456","symbol":" ABC ","name":null
            }}}
        """)!!
        assertEquals("ABC", snapshot.symbol)
        assertEquals("ABC", snapshot.name)
        assertEquals(1.25e-12, snapshot.priceUsd!!, 0.0)
        assertEquals(0.0, snapshot.liquidityUsd!!, 0.0)
        assertEquals(-5.5, snapshot.priceChange24hPct!!, 0.0)
        assertEquals(150.0, snapshot.volume24hUsd!!, 0.0)
        assertEquals(1234567890123456.0, snapshot.fdvUsd!!, 0.0)
        assertEquals(123L, snapshot.fetchedAtMs)
        assertEquals("fixture", snapshot.sourceLabel)
    }

    @Test
    fun impossibleNumbersDoNotBecomeThresholdsOrZeroQuotes() {
        for (bad in listOf("NaN", "-Infinity", "Infinity", "-0.01", "1e400", "1e-400", "0x1.0p2", "1,000")) {
            val snapshot = parse("""
                {"data":{"attributes":{
                    "price_usd":"$bad","total_reserve_in_usd":"$bad","fdv_usd":"$bad","volume_usd":{"h24":13}
                }}}
            """)!!
            assertEquals("UNKNOWN", snapshot.symbol)
            assertNull(bad, snapshot.priceUsd)
            assertNull(bad, snapshot.fdvUsd)
            assertNull(bad, snapshot.liquidityUsd)
            assertEquals(13.0, snapshot.volume24hUsd!!, 0.0)
        }
    }

    @Test
    fun wrongTokenNetworkOrContradictoryAddressIsRejected() {
        for (id in listOf("solana_X", "solana_abc", "eth_ABC")) {
            assertNull(parse("""{"data":{"id":"$id","attributes":{"price_usd":8}}}"""))
        }
        assertNull(parse("""{"data":{"id":"solana_ABC","attributes":{"address":"X","price_usd":8}}}"""))
    }

    @Test
    fun deepestPoolDoesNotInheritSmallerPoolDexOrDrawdown() {
        val snapshot = parse("""
            {"data":{"attributes":{"price_usd":"1"}},"included":[
              {"type":"pool","attributes":{"reserve_in_usd":"20","address":"small",
                "price_change_percentage":{"h24":"-90"}},"relationships":{"dex":{"data":{"id":"old"}}}},
              {"type":"pool","attributes":{"reserve_in_usd":"200","address":"large"}},
              {"type":"token","attributes":{"reserve_in_usd":"300"}}
            ]}
        """)!!
        assertEquals(200.0, snapshot.liquidityUsd!!, 0.0)
        assertEquals("large", snapshot.topPoolAddress)
        assertNull(snapshot.topPoolDex)
        assertNull(snapshot.priceChange24hPct)
    }

    @Test
    fun explicitZeroTotalReserveTakesPrecedenceOverPool() {
        val snapshot = parse("""
            {"data":{"attributes":{"total_reserve_in_usd":"0"}},"included":[
              {"type":"pool","attributes":{"reserve_in_usd":"NaN","address":"unknown"}},
              {"type":"pool","attributes":{"reserve_in_usd":"50","address":"known"}}
            ]}
        """)!!
        assertEquals(0.0, snapshot.liquidityUsd!!, 0.0)
        assertEquals("known", snapshot.topPoolAddress)
    }

    @Test
    fun batchUsesOnlyTheRequestedTokenAndItsRelatedPool() {
        val snapshot = parse("""
            {"data":[
              {"id":"solana_X","attributes":{"price_usd":100}},
              {"id":"solana_ABC","attributes":{"price_usd":2},
               "relationships":{"top_pools":{"data":[{"id":"p1"}]}}}
            ],"included":[
              {"id":"p2","type":"pool","attributes":{"reserve_in_usd":1000,"address":"other"}},
              {"id":"p1","type":"pool","attributes":{"reserve_in_usd":10,"address":"own"}}
            ]}
        """)!!
        assertEquals("ABC", snapshot.mint)
        assertEquals(2.0, snapshot.priceUsd!!, 0.0)
        assertEquals("own", snapshot.topPoolAddress)
        assertEquals(10.0, snapshot.liquidityUsd!!, 0.0)
    }

    @Test
    fun batchWithoutRelationshipsNeverBorrowsSharedPools() {
        val snapshot = parse("""
            {"data":[{"attributes":{"address":"ABC","price_usd":2}}],
             "included":[{"type":"pool","attributes":{"reserve_in_usd":1000,"address":"other"}}]}
        """)!!
        assertNull(snapshot.topPoolAddress)
        assertNull(snapshot.liquidityUsd)
    }

    @Test
    fun ambiguousOrUnidentifiedBatchDoesNotSelectFirstRow() {
        val token = """{"id":"solana_ABC","attributes":{"price_usd":3}}"""
        assertNull(parse("""{"data":[$token,$token]}"""))
        assertNull(parse("""{"data":[{"attributes":{"price_usd":3}}]}"""))
    }

    @Test
    fun malformedIdentityAndErrorEnvelopesCannotBecomeQuotes() {
        assertNull(parse("""{"data":{"id":null,"attributes":{"price_usd":1}}}"""))
        assertNull(parse("""{"data":{"type":"pool","attributes":{"price_usd":1}}}"""))
        assertNull(parse("""{"data":{"attributes":{"price_usd":1,"address":{}}}}"""))
        assertNull(parse("""{"error":"unavailable","data":{"attributes":{"price_usd":1}}}"""))
    }
}
