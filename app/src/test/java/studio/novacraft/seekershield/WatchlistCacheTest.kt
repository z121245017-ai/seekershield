package studio.novacraft.seekershield

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import studio.novacraft.seekershield.data.WatchlistCache
import studio.novacraft.seekershield.domain.AlertCondition
import studio.novacraft.seekershield.domain.PriceAlertRule
import studio.novacraft.seekershield.domain.SolanaPresets

class WatchlistCacheTest {
    private val data = mutableMapOf<String, String>()
    private fun reopen() = WatchlistCache({ data[it] }, { key, value -> data[key] = value })
    private val cache = reopen()
    private val mint = SolanaPresets.featured.first().mint
    private val rule = PriceAlertRule("id", mint, "JUP", AlertCondition.PRICE_ABOVE, 0.123456789012345)

    @Test fun missingAndDamagedPayloadsRemainReadable() {
        assertTrue(cache.getAlerts().isEmpty())
        assertTrue(cache.getRecentMints().isEmpty())
        data["alerts_json"] = "[{"
        data["recent_mints"] = "{}"
        assertTrue(cache.getAlerts().isEmpty())
        assertTrue(cache.getRecentMints().isEmpty())
        cache.updateAlerts { it + rule }
        cache.recordRecentMint(mint)
        assertEquals(listOf(rule), reopen().getAlerts())
        assertEquals(listOf(mint), reopen().getRecentMints())
    }

    @Test fun reloadPreservesPricePrecisionFlagsAndCooldown() {
        val rules = AlertCondition.entries.map { condition ->
            rule.copy(id = condition.name, condition = condition, enabled = condition != AlertCondition.PRICE_BELOW,
                lastTriggeredAtMs = 1_830_000_000_000L)
        }
        cache.updateAlerts { rules }
        assertEquals(rules, reopen().getAlerts())
    }

    @Test fun malformedEntriesCannotBecomeEnabledPriceAlerts() {
        fun entry(id: String) = JSONObject().put("id", id).put("mint", mint)
            .put("condition", "PRICE_BELOW").put("threshold", "0.00000000001")
        val rows = JSONArray().put(42).put(JSONObject.NULL)
            .put(entry(" ")).put(entry("badMint").put("mint", "not an address"))
            .put(entry("unknown").put("condition", "FUTURE_KIND"))
            .put(entry("invalid").put("enabled", "sometimes"))
        for (threshold in listOf("-1", "0", "NaN", "Infinity", "1e999")) {
            rows.put(entry(threshold).put("threshold", threshold))
        }
        rows.put(entry("ok"))
        data["alerts_json"] = rows.toString()
        val recovered = cache.getAlerts().single()
        assertEquals("ok", recovered.id)
        assertEquals(mint.take(6), recovered.symbol)
        assertEquals(1e-11, recovered.threshold, 0.0)
        assertTrue(recovered.enabled)
    }

    @Test fun firstValidRuleWinsDuplicateKeys() {
        val first = JSONObject().put("id", "duplicate").put("mint", mint)
            .put("condition", "PRICE_ABOVE").put("threshold", 1).put("enabled", false)
        data["alerts_json"] = JSONArray().put(first)
            .put(JSONObject(first.toString()).put("enabled", true)).toString()
        assertFalse(cache.getAlerts().single().enabled)
    }

    @Test fun separateReadersMergeInsertToggleAndDelete() {
        val another = reopen()
        cache.updateAlerts { it + rule }
        val second = rule.copy(id = "second")
        another.updateAlerts { it + second }
        cache.updateAlerts { list -> list.map { it.copy(enabled = false) } }
        another.updateAlerts { list -> list.filterNot { it.id == second.id } }
        assertEquals(listOf(rule.copy(enabled = false)), cache.getAlerts())
    }

    @Test fun recentMintsIgnoreGarbageWithoutConvertingObjectsToStrings() {
        data["recent_mints"] = """[{},null,123,"not a mint"," $mint ","$mint"]"""
        cache.recordRecentMint("invalid")
        assertEquals(listOf(mint), cache.getRecentMints())
    }

    @Test fun recentMintsMoveToFrontAndEvictOldestAfterTwelve() {
        // 31 leading zero bytes and a final byte in 1..13.
        val addresses = "23456789ABCDE".map { "1".repeat(31) + it }
        addresses.forEach(cache::recordRecentMint)
        assertEquals(addresses.reversed().take(12), reopen().getRecentMints())
        cache.recordRecentMint(addresses[1])
        assertEquals(listOf(addresses[1]) + addresses.reversed().take(11), reopen().getRecentMints())
        data["recent_mints"] = JSONArray(addresses).toString()
        assertEquals(addresses.take(12), cache.getRecentMints())
    }
}
