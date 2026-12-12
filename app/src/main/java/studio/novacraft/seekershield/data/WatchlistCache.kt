package studio.novacraft.seekershield.data

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import studio.novacraft.seekershield.domain.AlertCondition
import studio.novacraft.seekershield.domain.PriceAlertRule
import studio.novacraft.seekershield.domain.SolanaUriParser

/** SharedPreferences-compatible JSON storage. The activity and worker use separate instances. */
internal class WatchlistCache(
    private val read: (String) -> String?,
    private val write: (String, String) -> Unit
) {
    private companion object {
        val lock = Any()
        const val ALERTS = "alerts_json"
        const val RECENT = "recent_mints"
        const val MAX_RECENT = 12
    }

    private fun array(key: String): JSONArray = try {
        JSONArray(read(key) ?: "[]")
    } catch (_: JSONException) {
        JSONArray()
    }

    private fun JSONObject.toRule(): PriceAlertRule? {
        val id = (opt("id") as? String)?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val mint = (opt("mint") as? String)?.trim() ?: return null
        if (!SolanaUriParser.isValidBase58Address(mint)) return null
        val condition = AlertCondition.entries.firstOrNull { it.name == opt("condition") } ?: return null
        val threshold = optDouble("threshold", Double.NaN)
        if (!threshold.isFinite() || threshold <= 0.0) return null
        return PriceAlertRule(
            id, mint, (opt("symbol") as? String)?.takeIf { it.isNotBlank() } ?: mint.take(6),
            condition, threshold,
            enabled = if (has("enabled")) opt("enabled") as? Boolean ?: return null else true,
            lastTriggeredAtMs = optLong("lastTriggeredAtMs", 0L).coerceAtLeast(0L)
        )
    }

    fun getAlerts(): List<PriceAlertRule> {
        val items = array(ALERTS)
        return (0 until items.length()).mapNotNull { items.optJSONObject(it)?.toRule() }.distinctBy { it.id }
    }

    fun updateAlerts(transform: (List<PriceAlertRule>) -> List<PriceAlertRule>): List<PriceAlertRule> =
        synchronized(lock) {
            val current = getAlerts()
            val updated = transform(current)
            if (updated != current) {
                val items = JSONArray()
                for (rule in updated) {
                    items.put(JSONObject()
                        .put("id", rule.id)
                        .put("mint", rule.mint)
                        .put("symbol", rule.symbol)
                        .put("condition", rule.condition.name)
                        .put("threshold", rule.threshold)
                        .put("enabled", rule.enabled)
                        .put("lastTriggeredAtMs", rule.lastTriggeredAtMs))
                }
                write(ALERTS, items.toString())
            }
            updated
        }

    fun getRecentMints(): List<String> {
        val items = array(RECENT)
        return (0 until items.length()).asSequence()
            .mapNotNull { (items.opt(it) as? String)?.trim() }
            .filter(SolanaUriParser::isValidBase58Address)
            .distinct().take(MAX_RECENT).toList()
    }

    fun recordRecentMint(mint: String) {
        val address = mint.trim()
        if (!SolanaUriParser.isValidBase58Address(address)) return
        synchronized(lock) {
            val recent = (listOf(address) + getRecentMints()).distinct().take(MAX_RECENT)
            write(RECENT, JSONArray(recent).toString())
        }
    }
}
