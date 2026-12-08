package studio.novacraft.seekershield.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import studio.novacraft.seekershield.domain.OnChainMintTelemetry
import studio.novacraft.seekershield.domain.TokenRiskEngine
import java.math.BigDecimal
import java.math.MathContext
import java.util.concurrent.TimeUnit

class SolanaRpcClient(
    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build(),
    private val endpoints: List<String> = listOf(
        "https://api.mainnet-beta.solana.com",
        "https://solana-rpc.publicnode.com"
    )
) {
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    suspend fun fetchMintTelemetry(mint: String, customRpcUrl: String? = null): OnChainMintTelemetry? =
        withContext(Dispatchers.IO) {
            val candidates = buildList {
                val custom = customRpcUrl?.trim().orEmpty()
                if (custom.startsWith("https://") || custom.startsWith("http://")) {
                    add(custom)
                }
                addAll(endpoints)
            }

            for (rpc in candidates) {
                try {
                    val accountRes = rpcCall(
                        rpc,
                        "getAccountInfo",
                        JSONArray().put(mint).put(JSONObject().put("encoding", "jsonParsed"))
                    ) ?: continue

                    val largestRes = rpcCall(
                        rpc,
                        "getTokenLargestAccounts",
                        JSONArray().put(mint)
                    )

                    val parsed = parseTelemetry(mint, accountRes, largestRes, rpc)
                    if (parsed != null) return@withContext parsed
                } catch (_: Exception) {
                    // Failover to next Solana RPC endpoint
                }
            }
            null
        }

    private fun rpcCall(rpcUrl: String, method: String, params: JSONArray): JSONObject? {
        val payload = JSONObject()
            .put("jsonrpc", "2.0")
            .put("id", 1)
            .put("method", method)
            .put("params", params)
            .toString()

        val req = Request.Builder()
            .url(rpcUrl)
            .post(payload.toRequestBody(jsonMedia))
            .header("User-Agent", "SeekerShield-Android/1.0")
            .build()

        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            val body = resp.body?.string().orEmpty()
            if (body.isBlank()) return null
            val obj = JSONObject(body)
            if (obj.has("error")) return null
            return obj
        }
    }

    companion object {
        fun parseTelemetry(
            mint: String,
            accountInfoResp: JSONObject,
            largestAccountsResp: JSONObject?,
            rpcEndpointUsed: String
        ): OnChainMintTelemetry? {
            val value = accountInfoResp.optJSONObject("result")?.optJSONObject("value") ?: return null
            val owner = value.optString("owner", "")
            val parsedInfo = value.optJSONObject("data")
                ?.optJSONObject("parsed")
                ?.optJSONObject("info") ?: return null

            val decimals = parsedInfo.optInt("decimals", 0)
            val supplyRaw = parsedInfo.optString("supply", "0")
            val mintAuth = parsedInfo.optString("mintAuthority", "").takeIf { it.isNotBlank() && it != "null" }
            val freezeAuth = parsedInfo.optString("freezeAuthority", "").takeIf { it.isNotBlank() && it != "null" }

            var top10Pct: Double? = null
            var top1Pct: Double? = null
            var largestCount = 0

            val supplyDec = supplyRaw.toBigDecimalOrNull()
            val accounts = largestAccountsResp?.optJSONObject("result")?.optJSONArray("value")
            if (accounts != null && supplyDec != null && supplyDec > BigDecimal.ZERO) {
                largestCount = accounts.length()
                var sumTop10 = BigDecimal.ZERO
                var top1 = BigDecimal.ZERO
                val limit = minOf(10, accounts.length())
                for (i in 0 until limit) {
                    val amtStr = accounts.optJSONObject(i)?.optString("amount", "0") ?: "0"
                    val amt = amtStr.toBigDecimalOrNull() ?: BigDecimal.ZERO
                    if (i == 0) top1 = amt
                    sumTop10 = sumTop10.add(amt)
                }
                val hundred = BigDecimal(100)
                top10Pct = sumTop10.multiply(hundred).divide(supplyDec, MathContext.DECIMAL64).toDouble()
                top1Pct = top1.multiply(hundred).divide(supplyDec, MathContext.DECIMAL64).toDouble()
            }

            return OnChainMintTelemetry(
                mint = mint,
                ownerProgram = owner,
                isToken2022 = owner == TokenRiskEngine.TOKEN_2022_PROGRAM,
                decimals = decimals,
                supplyRaw = supplyRaw,
                mintAuthority = mintAuth,
                freezeAuthority = freezeAuth,
                top10HolderPct = top10Pct,
                top1HolderPct = top1Pct,
                largestAccountsCount = largestCount,
                rpcEndpointUsed = rpcEndpointUsed
            )
        }
    }
}
