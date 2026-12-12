package studio.novacraft.seekershield

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import studio.novacraft.seekershield.domain.MarketSnapshot
import studio.novacraft.seekershield.domain.OnChainMintTelemetry
import studio.novacraft.seekershield.domain.RiskLevel
import studio.novacraft.seekershield.domain.SolanaPresets
import studio.novacraft.seekershield.domain.TokenRiskEngine

class RiskBoundaryTest {
    private val mint = SolanaPresets.featured.first().mint
    private val deep = MarketSnapshot(
        mint, "JUP", "Jupiter", 0.25, 0.0, 100_000.0, 1_000.0, null, null, null, "fixture", 1L
    )
    private val revoked = OnChainMintTelemetry(
        mint, "TokenkegQfeZyiNwAJbNbGKPFXCWuBvf9Ss623VQ5DA", false, 6, "1000",
        null, null, 20.0, 10.0, 20, "offline"
    )

    private fun evaluate(market: MarketSnapshot? = deep, chain: OnChainMintTelemetry? = revoked) =
        TokenRiskEngine.evaluate(mint, market, chain, nowMs = 42, errorNote = "test")

    @Test
    fun holderBandsUseInclusiveLowerBounds() {
        for ((pct, id, score) in listOf(
            Triple(29.999, "TOP10_HEALTHY", 100),
            Triple(30.0, "TOP10_MODERATE", 94),
            Triple(49.999, "TOP10_MODERATE", 94),
            Triple(50.0, "TOP10_HIGH", 86),
            Triple(79.999, "TOP10_HIGH", 86),
            Triple(80.0, "TOP10_EXTREME", 75),
            Triple(100.0, "TOP10_EXTREME", 75)
        )) {
            val report = evaluate(chain = revoked.copy(top10HolderPct = pct))
            assertEquals(id, report.flags.single { it.id.startsWith("TOP10_") }.id)
            assertEquals(score, report.score)
        }
    }

    @Test
    fun liquidityBandsUseExclusiveUpperBounds() {
        for ((reserve, id, score) in listOf(
            Triple(0.0, "LIQ_TINY", 75),
            Triple(9_999.99, "LIQ_TINY", 75),
            Triple(10_000.0, "LIQ_LOW", 88),
            Triple(99_999.99, "LIQ_LOW", 88),
            Triple(100_000.0, "LIQ_DEEP", 100)
        )) {
            val report = evaluate(deep.copy(liquidityUsd = reserve))
            assertEquals(id, report.flags.single { it.id.startsWith("LIQ_") }.id)
            assertEquals(score, report.score)
        }
    }

    @Test
    fun drawdownAtMinusFortyAndVolumeBelowOneThousandStack() {
        assertEquals(100, evaluate(deep.copy(priceChange24hPct = -39.999)).score)
        val report = evaluate(deep.copy(priceChange24hPct = -40.0, volume24hUsd = 999.99))
        assertEquals(setOf("VOL_DEAD", "DRAWDOWN_24H"), report.flags.filter { it.deduction > 0 }.map { it.id }.toSet())
        assertEquals(80, report.score)
        assertEquals(RiskLevel.SAFE, report.riskLevel)
    }

    @Test
    fun scoreCutoffsMatchTheSwapGuard() {
        val falling = deep.copy(priceChange24hPct = -40.0)
        val tiny = falling.copy(liquidityUsd = 1.0)
        val moderate = revoked.copy(top10HolderPct = 30.0)
        val rows = listOf(
            Triple(evaluate(null, moderate), 79, RiskLevel.CAUTION),
            Triple(evaluate(falling, revoked.copy(mintAuthority = "issuer")), 60, RiskLevel.CAUTION),
            Triple(evaluate(tiny, moderate), 59, RiskLevel.ELEVATED),
            Triple(evaluate(tiny, revoked.copy(top10HolderPct = 80.0)), 40, RiskLevel.ELEVATED),
            Triple(evaluate(falling.copy(liquidityUsd = 12_000.0),
                revoked.copy(freezeAuthority = "issuer", top10HolderPct = 50.0)), 39, RiskLevel.CRITICAL)
        )
        for ((report, score, level) in rows) {
            assertEquals(score, report.score)
            assertEquals(level, report.riskLevel)
            assertEquals(100 - score, report.flags.sumOf { it.deduction })
        }
    }

    @Test
    fun severeDeductionsClampAtZeroAndRetainAllEvidence() {
        val report = evaluate(
            deep.copy(liquidityUsd = 0.0, volume24hUsd = 0.0, priceChange24hPct = -95.0),
            revoked.copy(isToken2022 = true, mintAuthority = "a", freezeAuthority = "b", top10HolderPct = 99.0)
        )
        assertEquals(133, report.flags.sumOf { it.deduction })
        assertEquals(0, report.score)
        assertEquals(RiskLevel.CRITICAL, report.riskLevel)
    }

    @Test
    fun missingBothSourcesKeepsExistingDeductionsAndTimestamp() {
        val report = evaluate(null, null)
        assertEquals(70, report.score)
        assertEquals(listOf("RPC_UNAVAILABLE", "MARKET_UNINDEXED"), report.flags.map { it.id })
        assertEquals(42L, report.scannedAtMs)
        assertEquals("test", report.errorNote)
    }

    @Test
    fun otherMintsCannotSupplyAnotherTokensEvidence() {
        val other = SolanaPresets.featured.last().mint
        val report = evaluate(deep.copy(mint = other), revoked.copy(mint = other))
        assertNull(report.onChain)
        assertNull(report.market)
        assertEquals(evaluate(null, null), report)
    }

    @Test
    fun invalidMetricsNeverClaimHealthyHoldersOrDeepLiquidity() {
        for (bad in listOf(null, -1.0, Double.NaN, Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY)) {
            val report = evaluate(
                deep.copy(liquidityUsd = bad, volume24hUsd = bad, priceChange24hPct = bad),
                revoked.copy(top10HolderPct = bad)
            )
            assertFalse(report.flags.any { it.id.startsWith("TOP10") || it.id.startsWith("LIQ") })
            assertTrue(report.flags.all { it.id.endsWith("_REVOKED") })
        }
        assertFalse(evaluate(chain = revoked.copy(top10HolderPct = 100.01)).flags.any { it.id.startsWith("TOP10") })
    }
}
