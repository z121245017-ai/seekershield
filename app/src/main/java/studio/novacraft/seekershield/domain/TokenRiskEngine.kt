package studio.novacraft.seekershield.domain

import kotlin.math.max
import kotlin.math.min

object TokenRiskEngine {
    const val TOKEN_2022_PROGRAM = "TokenzQdBNbLqP5VEhdkAS6EPFLC1PHnBqCXEpPxuEb"

    fun evaluate(
        mint: String,
        market: MarketSnapshot?,
        onChain: OnChainMintTelemetry?,
        nowMs: Long = System.currentTimeMillis(),
        errorNote: String? = null
    ): TokenAuditReport {
        val flags = mutableListOf<RiskFlag>()
        var score = 100

        if (onChain != null) {
            if (!onChain.mintAuthority.isNullOrBlank()) {
                flags += RiskFlag(
                    id = "MINT_AUTH_ACTIVE",
                    title = "Active Mint Authority",
                    detail = "Issuer (${onChain.mintAuthority.take(6)}...${onChain.mintAuthority.takeLast(4)}) can mint unlimited supply at any time.",
                    severity = RiskLevel.CRITICAL,
                    deduction = 30
                )
                score -= 30
            } else {
                flags += RiskFlag(
                    id = "MINT_AUTH_REVOKED",
                    title = "Mint Authority Revoked",
                    detail = "Verified directly via Solana RPC getAccountInfo: mintAuthority is null.",
                    severity = RiskLevel.SAFE,
                    deduction = 0
                )
            }

            if (!onChain.freezeAuthority.isNullOrBlank()) {
                flags += RiskFlag(
                    id = "FREEZE_AUTH_ACTIVE",
                    title = "Active Freeze Authority",
                    detail = "Issuer (${onChain.freezeAuthority.take(6)}...${onChain.freezeAuthority.takeLast(4)}) can freeze buyer token accounts.",
                    severity = RiskLevel.CRITICAL,
                    deduction = 25
                )
                score -= 25
            } else {
                flags += RiskFlag(
                    id = "FREEZE_AUTH_REVOKED",
                    title = "Freeze Authority Revoked",
                    detail = "Verified directly via Solana RPC getAccountInfo: freezeAuthority is null.",
                    severity = RiskLevel.SAFE,
                    deduction = 0
                )
            }

            if (onChain.isToken2022) {
                flags += RiskFlag(
                    id = "TOKEN_2022_PROGRAM",
                    title = "SPL Token-2022 Program",
                    detail = "Uses Token-2022 extensions; inspect transfer fees, permanent delegate, or freeze hooks before large swaps.",
                    severity = RiskLevel.CAUTION,
                    deduction = 8
                )
                score -= 8
            }

            val top10 = onChain.top10HolderPct
            if (top10 != null) {
                when {
                    top10 >= 80.0 -> {
                        flags += RiskFlag(
                            id = "TOP10_EXTREME",
                            title = "Extreme Holder Concentration",
                            detail = "Top-10 token accounts control ${"%.2f".format(top10)}% of circulating supply (recomputed from Solana RPC).",
                            severity = RiskLevel.CRITICAL,
                            deduction = 25
                        )
                        score -= 25
                    }
                    top10 >= 50.0 -> {
                        flags += RiskFlag(
                            id = "TOP10_HIGH",
                            title = "Elevated Top-10 Concentration",
                            detail = "Top-10 token accounts hold ${"%.2f".format(top10)}% of total supply.",
                            severity = RiskLevel.ELEVATED,
                            deduction = 14
                        )
                        score -= 14
                    }
                    top10 >= 30.0 -> {
                        flags += RiskFlag(
                            id = "TOP10_MODERATE",
                            title = "Moderate Top-10 Concentration",
                            detail = "Top-10 token accounts hold ${"%.2f".format(top10)}% of total supply.",
                            severity = RiskLevel.CAUTION,
                            deduction = 6
                        )
                        score -= 6
                    }
                    else -> {
                        flags += RiskFlag(
                            id = "TOP10_HEALTHY",
                            title = "Distributed Holder Base",
                            detail = "Top-10 token accounts hold ${"%.2f".format(top10)}% of total supply.",
                            severity = RiskLevel.SAFE,
                            deduction = 0
                        )
                    }
                }
            }
        } else {
            flags += RiskFlag(
                id = "RPC_UNAVAILABLE",
                title = "On-Chain RPC Telemetry Unavailable",
                detail = "Could not verify mint/freeze authorities via Solana RPC.",
                severity = RiskLevel.CAUTION,
                deduction = 15
            )
            score -= 15
        }

        if (market != null) {
            val liq = market.liquidityUsd
            if (liq != null) {
                when {
                    liq < 10_000.0 -> {
                        flags += RiskFlag(
                            id = "LIQ_TINY",
                            title = "Critical Thin Liquidity",
                            detail = "CoinGecko Onchain reserve is only $${"%,.0f".format(liq)} — extreme slippage / rug risk.",
                            severity = RiskLevel.CRITICAL,
                            deduction = 25
                        )
                        score -= 25
                    }
                    liq < 100_000.0 -> {
                        flags += RiskFlag(
                            id = "LIQ_LOW",
                            title = "Low Pool Liquidity",
                            detail = "CoinGecko Onchain liquidity is $${"%,.0f".format(liq)}.",
                            severity = RiskLevel.ELEVATED,
                            deduction = 12
                        )
                        score -= 12
                    }
                    else -> {
                        flags += RiskFlag(
                            id = "LIQ_DEEP",
                            title = "Deep DEX Liquidity",
                            detail = "CoinGecko Onchain liquidity: $${"%,.0f".format(liq)}.",
                            severity = RiskLevel.SAFE,
                            deduction = 0
                        )
                    }
                }
            }

            val vol = market.volume24hUsd
            if (vol != null && vol < 1_000.0) {
                flags += RiskFlag(
                    id = "VOL_DEAD",
                    title = "Near-Zero 24h Volume",
                    detail = "24h DEX volume is $${"%,.0f".format(vol)}; exit liquidity may be illiquid.",
                    severity = RiskLevel.ELEVATED,
                    deduction = 10
                )
                score -= 10
            }

            val chg = market.priceChange24hPct
            if (chg != null && chg <= -40.0) {
                flags += RiskFlag(
                    id = "DRAWDOWN_24H",
                    title = "Severe 24h Drawdown",
                    detail = "Token dropped ${"%.1f".format(chg)}% over the past 24 hours.",
                    severity = RiskLevel.ELEVATED,
                    deduction = 10
                )
                score -= 10
            }
        } else {
            flags += RiskFlag(
                id = "MARKET_UNINDEXED",
                title = "Unindexed on CoinGecko Onchain",
                detail = "No active Solana DEX pool found on CoinGecko / GeckoTerminal for this mint.",
                severity = RiskLevel.ELEVATED,
                deduction = 15
            )
            score -= 15
        }

        val clamped = min(100, max(0, score))
        val level = when {
            clamped >= 80 -> RiskLevel.SAFE
            clamped >= 60 -> RiskLevel.CAUTION
            clamped >= 40 -> RiskLevel.ELEVATED
            else -> RiskLevel.CRITICAL
        }

        return TokenAuditReport(
            mint = mint,
            market = market,
            onChain = onChain,
            score = clamped,
            riskLevel = level,
            flags = flags,
            scannedAtMs = nowMs,
            errorNote = errorNote
        )
    }
}
