package studio.novacraft.seekershield.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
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
        .callTimeout(30, TimeUnit.SECONDS)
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

            var partial: OnChainMintTelemetry? = null
            for (rpc in candidates.distinct()) {
                ensureActive()
                try {
                    val accountRes = rpcCall(
                        rpc,
                        "getAccountInfo",
                        JSONArray().put(mint).put(JSONObject().put("encoding", "jsonParsed"))
                    ) ?: continue

                    // Keep verified authorities if the optional holder query times out.
                    val account = parseTelemetry(mint, accountRes, null, rpc) ?: continue
                    if (account.supplyRaw == "0") return@withContext account
                    if (partial == null) partial = account
                    ensureActive()
                    val largestRes = rpcCall(
                        rpc,
                        "getTokenLargestAccounts",
                        JSONArray().put(mint)
                    )

                    val parsed = parseTelemetry(mint, accountRes, largestRes, rpc)
                    if (parsed?.top10HolderPct != null) return@withContext parsed
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    // Failover to next Solana RPC endpoint
                }
            }
            partial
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
            if (!obj.isNull("error")) return null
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
            if (!accountInfoResp.isNull("error")) return null
            val value = accountInfoResp.optJSONObject("result")?.optJSONObject("value") ?: return null
            val owner = value.optString("owner")
            if (owner != SPL_TOKEN_PROGRAM && owner != TokenRiskEngine.TOKEN_2022_PROGRAM) return null
            val parsed = value.optJSONObject("data")?.optJSONObject("parsed") ?: return null
            if (parsed.has("type") && parsed.optString("type") != "mint") return null
            val info = parsed.optJSONObject("info") ?: return null
            if (info.has("isInitialized") && info.opt("isInitialized") != true) return null
            val decimals = info.optString("decimals").toIntOrNull()?.takeIf { it in 0..255 } ?: return null
            val supply = rawUnits(info.optString("supply")) ?: return null
            // Only explicit JSON null means a revoked authority. A missing field proves nothing.
            for (field in listOf("mintAuthority", "freezeAuthority")) {
                if (!info.has(field)) return null
                if (!info.isNull(field)) {
                    val authority = info.opt(field) as? String ?: return null
                    if (authority.isBlank() || authority == "null") return null
                }
            }

            val accounts = largestAccountsResp?.takeIf { it.isNull("error") }
                ?.optJSONObject("result")?.optJSONArray("value")
            val amounts = accounts?.let { holderAmounts(it, supply) }.orEmpty()
            fun percentage(amount: BigDecimal): BigDecimal =
                amount.movePointRight(2).divide(supply, MathContext.DECIMAL128)
            val top10 = if (amounts.isEmpty()) null else percentage(amounts.take(10).sumOf { it })

            return OnChainMintTelemetry(
                mint = mint,
                ownerProgram = owner,
                isToken2022 = owner == TokenRiskEngine.TOKEN_2022_PROGRAM,
                decimals = decimals,
                supplyRaw = supply.toPlainString(),
                mintAuthority = info.opt("mintAuthority") as? String,
                freezeAuthority = info.opt("freezeAuthority") as? String,
                top10HolderPct = top10?.toDouble(),
                top10HolderPctDecimal = top10,
                top1HolderPct = amounts.firstOrNull()?.let(::percentage)?.toDouble(),
                largestAccountsCount = amounts.size,
                rpcEndpointUsed = rpcEndpointUsed
            )
        }

        private const val SPL_TOKEN_PROGRAM = "TokenkegQfeZyiNwAJbNbGKPFXCWuBvf9Ss623VQ5DA"
        private val maxUnits = BigDecimal("18446744073709551615")

        private fun rawUnits(value: String): BigDecimal? {
            if (value.length !in 1..20 || value.any { it !in '0'..'9' }) return null
            return value.toBigDecimal().takeIf { it <= maxUnits }
        }

        private fun holderAmounts(accounts: JSONArray, supply: BigDecimal): List<BigDecimal>? {
            if (supply.signum() == 0 || accounts.length() == 0) return null
            val addresses = mutableSetOf<String>()
            val amounts = (0 until accounts.length()).map { index ->
                val account = accounts.optJSONObject(index) ?: return null
                if (account.has("address")) {
                    val address = (account.opt("address") as? String)?.trim() ?: return null
                    if (address.isEmpty() || !addresses.add(address)) return null
                }
                rawUnits(account.optString("amount")) ?: return null
            }
            val total = amounts.sumOf { it }
            if (total.signum() == 0 || total > supply) return null
            return amounts.sortedDescending()
        }
    }
}
