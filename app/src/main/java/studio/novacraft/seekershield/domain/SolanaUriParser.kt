package studio.novacraft.seekershield.domain

import java.net.URI
import java.net.URLDecoder

object SolanaUriParser {
    private val BASE58_REGEX = Regex("^[1-9A-HJ-NP-Za-km-z]{32,44}$")
    private val EMBEDDED_BASE58 = Regex("([1-9A-HJ-NP-Za-km-z]{32,44})")

    fun isValidBase58Address(candidate: String): Boolean {
        val trimmed = candidate.trim()
        return BASE58_REGEX.matches(trimmed)
    }

    fun parse(rawInput: String): ParsedScanTarget? {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return null

        // 1. Direct Base58 Solana mint address
        if (isValidBase58Address(trimmed)) {
            return ParsedScanTarget(mint = trimmed, sourceFormat = "Raw Solana Mint")
        }

        // 2. Solana Pay URI: solana:<recipient>?spl-token=<mint>&amount=10&label=Foo
        if (trimmed.startsWith("solana:", ignoreCase = true)) {
            val withoutScheme = trimmed.substringAfter(":")
            val pathPart = withoutScheme.substringBefore("?").trim()
            val queryPart = withoutScheme.substringAfter("?", "")
            val params = parseQuery(queryPart)
            val splToken = params["spl-token"]?.takeIf { isValidBase58Address(it) }
            val recipient = pathPart.takeIf { isValidBase58Address(it) }
            val mint = splToken ?: recipient ?: return null
            val amount = params["amount"]?.toDoubleOrNull()
            val label = params["label"]?.takeIf { it.isNotBlank() }
            return ParsedScanTarget(
                mint = mint,
                sourceFormat = if (splToken != null) "Solana Pay SPL-Token QR" else "Solana Pay URI",
                label = label,
                suggestedAmount = amount
            )
        }

        // 3. Popular explorer / DEX / CoinGecko URLs
        if (trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)) {
            try {
                val uri = URI(trimmed)
                val host = (uri.host ?: "").lowercase()
                val queryParams = parseQuery(uri.rawQuery ?: "")
                // Jupiter swap URL: https://jup.ag/swap/SOL-<MINT> or outputMint=<MINT>
                val jupParam = listOf("outputMint", "inputMint", "token", "mint", "address")
                    .firstNotNullOfOrNull { k -> queryParams[k]?.takeIf { isValidBase58Address(it) } }
                if (jupParam != null) {
                    return ParsedScanTarget(mint = jupParam, sourceFormat = "URL Query ($host)")
                }
                val segments = (uri.path ?: "").split("/", "-", "_").filter { it.isNotBlank() }
                val segMatch = segments.lastOrNull { isValidBase58Address(it) }
                if (segMatch != null) {
                    return ParsedScanTarget(mint = segMatch, sourceFormat = "Explorer/DEX URL ($host)")
                }
            } catch (_: Exception) {
                // Fall through to generic Base58 extraction
            }
        }

        // 4. Fallback: extract first plausible Solana mint from pasted chat / screenshot text
        val match = EMBEDDED_BASE58.find(trimmed)?.groupValues?.getOrNull(1)
        if (match != null && isValidBase58Address(match)) {
            return ParsedScanTarget(mint = match, sourceFormat = "Extracted Mint Address")
        }
        return null
    }

    private fun parseQuery(rawQuery: String): Map<String, String> {
        if (rawQuery.isBlank()) return emptyMap()
        val result = LinkedHashMap<String, String>()
        for (pair in rawQuery.split("&")) {
            if (pair.isBlank()) continue
            val idx = pair.indexOf('=')
            if (idx > 0) {
                val k = decode(pair.substring(0, idx)).lowercase()
                val v = decode(pair.substring(idx + 1))
                result[k] = v
            }
        }
        return result
    }

    private fun decode(s: String): String = try {
        URLDecoder.decode(s, "UTF-8")
    } catch (_: Exception) {
        s
    }
}
