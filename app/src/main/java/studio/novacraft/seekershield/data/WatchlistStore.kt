package studio.novacraft.seekershield.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import studio.novacraft.seekershield.domain.AlertCondition
import studio.novacraft.seekershield.domain.PriceAlertRule

class WatchlistStore(context: Context) {
    private val prefs = context.getSharedPreferences("seekershield_prefs", Context.MODE_PRIVATE)

    fun getCoinGeckoApiKey(): String = prefs.getString("cg_api_key", "") ?: ""
    fun setCoinGeckoApiKey(key: String) {
        prefs.edit().putString("cg_api_key", key.trim()).apply()
    }

    fun getCustomRpcUrl(): String = prefs.getString("custom_rpc", "") ?: ""
    fun setCustomRpcUrl(url: String) {
        prefs.edit().putString("custom_rpc", url.trim()).apply()
    }

    fun getConnectedWalletLabel(): String = prefs.getString("wallet_label", "") ?: ""
    fun setConnectedWalletLabel(label: String) {
        prefs.edit().putString("wallet_label", label).apply()
    }

    fun getAlerts(): List<PriceAlertRule> {
        val raw = prefs.getString("alerts_json", "[]") ?: "[]"
        val out = mutableListOf<PriceAlertRule>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val cond = try {
                    AlertCondition.valueOf(o.optString("condition", AlertCondition.PRICE_ABOVE.name))
                } catch (_: Exception) {
                    AlertCondition.PRICE_ABOVE
                }
                out += PriceAlertRule(
                    id = o.optString("id"),
                    mint = o.optString("mint"),
                    symbol = o.optString("symbol"),
                    condition = cond,
                    threshold = o.optDouble("threshold", 0.0),
                    enabled = o.optBoolean("enabled", true),
                    lastTriggeredAtMs = o.optLong("lastTriggeredAtMs", 0L)
                )
            }
        } catch (_: Exception) {}
        return out
    }

    fun saveAlerts(alerts: List<PriceAlertRule>) {
        val arr = JSONArray()
        for (a in alerts) {
            arr.put(
                JSONObject()
                    .put("id", a.id)
                    .put("mint", a.mint)
                    .put("symbol", a.symbol)
                    .put("condition", a.condition.name)
                    .put("threshold", a.threshold)
                    .put("enabled", a.enabled)
                    .put("lastTriggeredAtMs", a.lastTriggeredAtMs)
            )
        }
        prefs.edit().putString("alerts_json", arr.toString()).apply()
    }

    fun getRecentMints(): List<String> {
        val raw = prefs.getString("recent_mints", "[]") ?: "[]"
        val out = mutableListOf<String>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val m = arr.optString(i)
                if (m.isNotBlank()) out += m
            }
        } catch (_: Exception) {}
        return out
    }

    fun recordRecentMint(mint: String) {
        val list = getRecentMints().filterNot { it == mint }.toMutableList()
        list.add(0, mint)
        val trimmed = list.take(12)
        val arr = JSONArray()
        trimmed.forEach { arr.put(it) }
        prefs.edit().putString("recent_mints", arr.toString()).apply()
    }
}
