package studio.novacraft.seekershield.domain

import java.math.BigDecimal
import java.math.BigInteger
import java.net.URI
import java.net.URISyntaxException
import java.net.URLDecoder

object SolanaUriParser {
    private const val BASE58 = "123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz"
    private val radix = BigInteger.valueOf(58)
    private val embeddedLink = Regex("""(?i)(?<![a-z0-9])(?:solana:|https?://)\S+""")
    private val embeddedAddress = Regex("(?<![A-Za-z0-9])[1-9A-HJ-NP-Za-km-z]{32,44}(?![A-Za-z0-9])")
    private val decimalAmount = Regex("""[0-9]+(?:\.[0-9]+)?""")
    private val urlKeys = listOf("outputmint", "inputmint", "token", "mint", "address")

    fun isValidBase58Address(candidate: String): Boolean = isAddress(candidate.trim())

    private fun isAddress(value: String): Boolean {
        if (value.length !in 32..44) return false
        var decoded = BigInteger.ZERO
        for (char in value) {
            val digit = BASE58.indexOf(char)
            if (digit < 0) return false
            decoded = decoded.multiply(radix).add(BigInteger.valueOf(digit.toLong()))
        }
        // Each leading '1' encodes a zero byte, omitted from BigInteger.bitLength().
        return value.takeWhile { it == '1' }.length + (decoded.bitLength() + 7) / 8 == 32
    }

    fun parse(rawInput: String): ParsedScanTarget? {
        if (rawInput.length > 16_384) return null // Bound work on pasted data before splitting or decoding.
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return null
        if (isAddress(trimmed)) {
            return ParsedScanTarget(mint = trimmed, sourceFormat = "Raw Solana Mint")
        }

        // Never retry malformed structured input as free text: it can contain other addresses.
        if (trimmed.startsWith("solana:", ignoreCase = true)) {
            val payload = trimmed.substringAfter(':')
            val recipient = payload.substringBefore('?')
            if (!isAddress(recipient) || '#' in payload) return null
            val params = parseQuery(payload.substringAfter('?', "")) ?: return null
            val splToken = params["spl-token"]
            if (splToken != null && !isAddress(splToken)) return null
            return ParsedScanTarget(
                mint = splToken ?: recipient,
                sourceFormat = if (splToken != null) "Solana Pay SPL-Token QR" else "Solana Pay URI",
                label = params["label"]?.takeIf { it.isNotBlank() },
                suggestedAmount = params["amount"]?.let(::parseAmount)
            )
        }

        if (trimmed.startsWith("http:", true) || trimmed.startsWith("https:", true)) {
            val uri = try {
                URI(trimmed)
            } catch (_: URISyntaxException) {
                return null
            }
            val host = uri.host?.lowercase() ?: return null
            val params = parseQuery(uri.rawQuery.orEmpty()) ?: return null
            val path = uri.path.orEmpty().trimEnd('/')
            // A transaction signature is not a token, even if the path is truncated.
            if (path.startsWith("/tx/", ignoreCase = true)) return null
            // A malformed swap output must not silently select the input.
            val separator = path.lastIndexOfAny(charArrayOf('-', '_'))
            if ("outputmint" !in params && path.startsWith("/swap/", ignoreCase = true) && separator >= 0) {
                val output = path.substring(separator + 1)
                if (!isAddress(output)) return null
                return ParsedScanTarget(output, "Explorer/DEX URL ($host)")
            }
            val target = urlKeys.firstNotNullOfOrNull { params[it] }
            if (target != null) {
                if (!isAddress(target)) return null
                return ParsedScanTarget(target, "URL Query ($host)")
            }
            val mint = path.split("/", "-", "_").lastOrNull(::isAddress) ?: return null
            return ParsedScanTarget(mint, "Explorer/DEX URL ($host)")
        }

        // A pasted payment link can contain both the recipient and the intended mint.
        embeddedLink.find(trimmed)?.let { return parse(it.value) }
        val match = embeddedAddress.findAll(trimmed).firstOrNull { isAddress(it.value) } ?: return null
        return ParsedScanTarget(match.value, "Extracted Mint Address")
    }

    // Preserve the Double display contract, omitting suggestions that would silently change value.
    private fun parseAmount(raw: String): Double? {
        if (!decimalAmount.matches(raw)) return null
        val amount = raw.toDoubleOrNull() ?: return null
        return amount.takeIf { it.isFinite() && it > 0 && BigDecimal.valueOf(it).compareTo(BigDecimal(raw)) == 0 }
    }

    private fun parseQuery(rawQuery: String): Map<String, String>? {
        val result = mutableMapOf<String, String>()
        try {
            for (pair in rawQuery.splitToSequence('&')) {
                val key = URLDecoder.decode(pair.substringBefore('='), "UTF-8").lowercase()
                if (key.any { it.isWhitespace() || it.isISOControl() || it == '\uFFFD' }) return null
                // Solana Pay allows repeated references. Duplicate target fields are ambiguous.
                if (key in result && (key in urlKeys || key == "spl-token" || key == "amount")) return null
                result[key] = URLDecoder.decode(pair.substringAfter('=', ""), "UTF-8")
            }
        } catch (_: IllegalArgumentException) {
            return null
        }
        return result
    }
}
