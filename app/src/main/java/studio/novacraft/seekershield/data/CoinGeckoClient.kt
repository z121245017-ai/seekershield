package studio.novacraft.seekershield.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import studio.novacraft.seekershield.domain.MarketSnapshot
import java.util.concurrent.TimeUnit

class CoinGeckoClient(
    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()
) {
    suspend fun fetchSolanaToken(mint: String, analystApiKey: String? = null): MarketSnapshot? =
        withContext(Dispatchers.IO) {
            val key = analystApiKey?.trim().orEmpty()
            val urls = buildList {
                if (key.isNotEmpty()) {
                    add("https://pro-api.coingecko.com/api/v3/onchain/networks/solana/tokens/$mint?include=top_pools" to "CoinGecko Pro Onchain")
                }
                add("https://api.geckoterminal.com/api/v2/networks/solana/tokens/$mint?include=top_pools" to "CoinGecko / GeckoTerminal")
            }

            for ((url, label) in urls) {
                try {
                    val reqBuilder = Request.Builder()
                        .url(url)
                        .header("Accept", "application/json")
                        .header("User-Agent", "SeekerShield-Android/1.0")
                    if (key.isNotEmpty() && url.contains("pro-api.coingecko.com")) {
                        reqBuilder.header("x-cg-pro-api-key", key)
                    }
                    http.newCall(reqBuilder.build()).execute().use { resp ->
                        if (resp.isSuccessful) {
                            val body = resp.body?.string().orEmpty()
                            val parsed = parseOnchainTokenResponse(mint, body, label)
                            if (parsed != null) return@withContext parsed
                        }
                    }
                } catch (_: Exception) {
                    // Try fallback endpoint
                }
            }
            null
        }

    companion object {
        fun parseOnchainTokenResponse(
            mint: String,
            jsonBody: String,
            sourceLabel: String,
            nowMs: Long = System.currentTimeMillis()
        ): MarketSnapshot? {
            if (jsonBody.isBlank()) return null
            val root = JSONObject(jsonBody)
            val data = root.optJSONObject("data") ?: return null
            val attr = data.optJSONObject("attributes") ?: return null

            val symbol = attr.optString("symbol", "UNKNOWN").ifBlank { "UNKNOWN" }
            val name = attr.optString("name", symbol).ifBlank { symbol }
            val priceUsd = attr.optString("price_usd", "").toDoubleOrNull()
            val totalReserveUsd = attr.optString("total_reserve_in_usd", "").toDoubleOrNull()
            val fdvUsd = attr.optString("fdv_usd", "").toDoubleOrNull()
            val volObj = attr.optJSONObject("volume_usd")
            val vol24h = volObj?.optString("h24", "")?.toDoubleOrNull()

            var priceChange24h: Double? = null
            var topPoolDex: String? = null
            var topPoolAddress: String? = null
            var topPoolLiq: Double? = null

            val included = root.optJSONArray("included")
            if (included != null && included.length() > 0) {
                for (i in 0 until included.length()) {
                    val item = included.optJSONObject(i) ?: continue
                    if (item.optString("type") == "pool") {
                        val pAttr = item.optJSONObject("attributes") ?: continue
                        val pLiq = pAttr.optString("reserve_in_usd", "").toDoubleOrNull()
                        if (topPoolLiq == null || (pLiq != null && pLiq > topPoolLiq)) {
                            topPoolLiq = pLiq
                            topPoolAddress = pAttr.optString("address", "").ifBlank { null }
                            val pChg = pAttr.optJSONObject("price_change_percentage")
                                ?.optString("h24", "")?.toDoubleOrNull()
                            if (pChg != null) priceChange24h = pChg
                            val relDex = item.optJSONObject("relationships")
                                ?.optJSONObject("dex")
                                ?.optJSONObject("data")
                                ?.optString("id", "")
                            if (!relDex.isNullOrBlank()) topPoolDex = relDex
                        }
                    }
                }
            }

            return MarketSnapshot(
                mint = mint,
                symbol = symbol,
                name = name,
                priceUsd = priceUsd,
                priceChange24hPct = priceChange24h,
                liquidityUsd = totalReserveUsd ?: topPoolLiq,
                volume24hUsd = vol24h,
                fdvUsd = fdvUsd,
                topPoolDex = topPoolDex,
                topPoolAddress = topPoolAddress,
                sourceLabel = sourceLabel,
                fetchedAtMs = nowMs
            )
        }
    }
}
