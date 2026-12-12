package studio.novacraft.seekershield.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONException
import org.json.JSONObject
import studio.novacraft.seekershield.domain.MarketSnapshot
import java.util.concurrent.TimeUnit

class CoinGeckoClient(
    private val http: OkHttpClient = OkHttpClient.Builder()
        .callTimeout(30, TimeUnit.SECONDS)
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
                ensureActive()
                try {
                    val reqBuilder = Request.Builder()
                        .url(url)
                        .header("Accept", "application/json")
                        .header("User-Agent", "SeekerShield-Android/1.0")
                    if (key.isNotEmpty() && url.startsWith("https://pro-api.coingecko.com/")) {
                        reqBuilder.header("x-cg-pro-api-key", key)
                    }
                    http.newCall(reqBuilder.build()).execute().use { resp ->
                        if (resp.isSuccessful) {
                            val body = resp.body?.string().orEmpty()
                            val parsed = parseOnchainTokenResponse(mint, body, label)
                            if (parsed != null) return@withContext parsed
                        }
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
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
            val root = try {
                JSONObject(jsonBody)
            } catch (_: JSONException) {
                return null
            }
            if (!root.isNull("error") || (!root.isNull("errors") && root.optJSONArray("errors")?.length() != 0)) {
                return null
            }
            val tokens = root.optJSONArray("data")
            val data = if (tokens == null) {
                root.optJSONObject("data")?.takeIf { it.matches(mint, allowAnonymous = true) }
            } else {
                (0 until tokens.length()).mapNotNull { tokens.optJSONObject(it) }
                    .singleOrNull { it.matches(mint, allowAnonymous = false) }
            } ?: return null
            val attr = data.optJSONObject("attributes") ?: return null
            val symbol = attr.text("symbol") ?: "UNKNOWN"
            val name = attr.text("name") ?: symbol
            val priceUsd = attr.number("price_usd")
            val totalReserveUsd = attr.number("total_reserve_in_usd")
            val fdvUsd = attr.number("fdv_usd")
            val vol24h = attr.optJSONObject("volume_usd")?.number("h24")

            // A batch shares its included resources. Only use pools linked to this token.
            val relationships = data.optJSONObject("relationships")
            val links = relationships?.optJSONObject("top_pools")?.optJSONArray("data")
            val poolIds = links?.let { ids ->
                (0 until ids.length()).mapNotNull { ids.optJSONObject(it)?.text("id") }.toSet()
            }
            val included = root.optJSONArray("included")
            var pool: JSONObject? = null
            var poolLiquidity: Double? = null
            val unlinkedSingle = tokens == null && relationships?.has("top_pools") != true
            if (included != null && (unlinkedSingle || poolIds != null)) {
                for (i in 0 until included.length()) {
                    val item = included.optJSONObject(i) ?: continue
                    if (item.text("type") != "pool") continue
                    if (poolIds != null && item.text("id") !in poolIds) continue
                    val attributes = item.optJSONObject("attributes") ?: continue
                    val reserve = attributes.number("reserve_in_usd")
                    if (pool == null || (reserve != null && (poolLiquidity == null || reserve > poolLiquidity))) {
                        pool = item
                        poolLiquidity = reserve
                    }
                }
            }
            val poolAttr = pool?.optJSONObject("attributes")
            val change = poolAttr?.optJSONObject("price_change_percentage")?.number("h24", signed = true)
                ?: attr.optJSONObject("price_change_percentage")?.number("h24", signed = true)
            val liquidity = totalReserveUsd ?: poolLiquidity
            if (priceUsd == null && liquidity == null && vol24h == null && fdvUsd == null && change == null) {
                return null
            }

            return MarketSnapshot(
                mint = mint,
                symbol = symbol,
                name = name,
                priceUsd = priceUsd,
                priceChange24hPct = change,
                liquidityUsd = liquidity,
                volume24hUsd = vol24h,
                fdvUsd = fdvUsd,
                topPoolDex = pool?.optJSONObject("relationships")?.optJSONObject("dex")
                    ?.optJSONObject("data")?.text("id"),
                topPoolAddress = poolAttr?.text("address"),
                sourceLabel = sourceLabel,
                fetchedAtMs = nowMs
            )
        }

        private fun JSONObject.matches(mint: String, allowAnonymous: Boolean): Boolean {
            if (has("type") && text("type") != "token") return false
            val attr = optJSONObject("attributes") ?: return false
            val id = text("id")
            val address = attr.text("address")
            if ((has("id") && id == null) || (attr.has("address") && address == null)) return false
            if (id != null && id != "solana_$mint" && id != mint) return false
            if (address != null && address != mint) return false
            return allowAnonymous || id != null || address != null
        }

        private fun JSONObject.text(key: String): String? =
            (opt(key) as? String)?.trim()?.takeIf { it.isNotEmpty() && it != "null" }

        private fun JSONObject.number(key: String, signed: Boolean = false): Double? {
            val raw = opt(key) ?: return null
            if (raw !is Number && raw !is String) return null
            val amount = raw.toString().trim().toBigDecimalOrNull() ?: return null
            if (!signed && amount.signum() < 0) return null
            return amount.toDouble().takeIf { it.isFinite() && (it != 0.0 || amount.signum() == 0) }
        }
    }
}
