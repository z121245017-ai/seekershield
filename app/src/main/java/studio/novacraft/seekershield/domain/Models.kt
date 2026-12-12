package studio.novacraft.seekershield.domain

import java.math.BigDecimal

enum class RiskLevel(val label: String) {
    SAFE("LOW RISK"),
    CAUTION("CAUTION"),
    ELEVATED("ELEVATED"),
    CRITICAL("CRITICAL")
}

data class RiskFlag(
    val id: String,
    val title: String,
    val detail: String,
    val severity: RiskLevel,
    val deduction: Int
)

data class MarketSnapshot(
    val mint: String,
    val symbol: String,
    val name: String,
    val priceUsd: Double?,
    val priceChange24hPct: Double?,
    val liquidityUsd: Double?,
    val volume24hUsd: Double?,
    val fdvUsd: Double?,
    val topPoolDex: String?,
    val topPoolAddress: String?,
    val sourceLabel: String,
    val fetchedAtMs: Long
)

data class OnChainMintTelemetry(
    val mint: String,
    val ownerProgram: String,
    val isToken2022: Boolean,
    val decimals: Int,
    val supplyRaw: String,
    val mintAuthority: String?,
    val freezeAuthority: String?,
    val top10HolderPct: Double?,
    val top1HolderPct: Double?,
    val largestAccountsCount: Int,
    val rpcEndpointUsed: String,
    // Keep the RPC calculation for scoring even if the displayed Double rounds up to a cutoff.
    internal val top10HolderPctDecimal: BigDecimal? = null
)

data class TokenAuditReport(
    val mint: String,
    val market: MarketSnapshot?,
    val onChain: OnChainMintTelemetry?,
    val score: Int,
    val riskLevel: RiskLevel,
    val flags: List<RiskFlag>,
    val scannedAtMs: Long,
    val errorNote: String? = null
)

enum class AlertCondition(val label: String) {
    PRICE_ABOVE("Price Above USD"),
    PRICE_BELOW("Price Below USD"),
    LIQUIDITY_BELOW("Liquidity Below USD")
}

data class PriceAlertRule(
    val id: String,
    val mint: String,
    val symbol: String,
    val condition: AlertCondition,
    val threshold: Double,
    val enabled: Boolean = true,
    val lastTriggeredAtMs: Long = 0L
)

data class ParsedScanTarget(
    val mint: String,
    val sourceFormat: String,
    val label: String? = null,
    val suggestedAmount: Double? = null
)

data class PresetToken(
    val symbol: String,
    val name: String,
    val mint: String,
    val tag: String
)

object SolanaPresets {
    val featured = listOf(
        PresetToken("JUP", "Jupiter", "JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN", "DeFi"),
        PresetToken("PYUSD", "PayPal USD", "2b1kV6DkPAnxd5ixfnxCpjxmKwqjjaYmCZfHsFu24GXo", "Token-2022"),
        PresetToken("BONK", "Bonk", "DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263", "Meme"),
        PresetToken("RAY", "Raydium", "4k3Dyjzvzp8eMZWUXbBCjEvwSkkk59S5iCNLY3QrkX6R", "DEX"),
        PresetToken("WIF", "dogwifhat", "EKpQGSJtjMFqKZ9KQanSqYXRcF8fBopzLHYxdM65zcjm", "Meme"),
        PresetToken("USDC", "USD Coin", "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v", "Stable")
    )
}
