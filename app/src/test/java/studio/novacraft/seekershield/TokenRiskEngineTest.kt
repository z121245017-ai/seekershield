package studio.novacraft.seekershield

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import studio.novacraft.seekershield.domain.MarketSnapshot
import studio.novacraft.seekershield.domain.OnChainMintTelemetry
import studio.novacraft.seekershield.domain.RiskLevel
import studio.novacraft.seekershield.domain.TokenRiskEngine

class TokenRiskEngineTest {
    @Test
    fun scoresHealthyRevokedDeepLiquidityTokenAsSafe() {
        val market = MarketSnapshot(
            mint = "JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN",
            symbol = "JUP",
            name = "Jupiter",
            priceUsd = 0.20,
            priceChange24hPct = 2.4,
            liquidityUsd = 12_500_000.0,
            volume24hUsd = 8_000_000.0,
            fdvUsd = 2_000_000_000.0,
            topPoolDex = "orca",
            topPoolAddress = "pool1",
            sourceLabel = "CoinGecko",
            fetchedAtMs = 1000L
        )
        val chain = OnChainMintTelemetry(
            mint = market.mint,
            ownerProgram = "TokenkegQfeZyiNwAJbNbGKPFXCWuBvf9Ss623VQ5DA",
            isToken2022 = false,
            decimals = 6,
            supplyRaw = "1000000000000000",
            mintAuthority = null,
            freezeAuthority = null,
            top10HolderPct = 18.5,
            top1HolderPct = 5.0,
            largestAccountsCount = 20,
            rpcEndpointUsed = "https://api.mainnet-beta.solana.com"
        )
        val report = TokenRiskEngine.evaluate(market.mint, market, chain, nowMs = 1000L)
        assertEquals(100, report.score)
        assertEquals(RiskLevel.SAFE, report.riskLevel)
    }

    @Test
    fun flagsActiveAuthoritiesConcentratedThinPoolAsCritical() {
        val market = MarketSnapshot(
            mint = "FakeRugMint11111111111111111111111111111111",
            symbol = "RUG",
            name = "Rug Token",
            priceUsd = 0.0001,
            priceChange24hPct = -65.0,
            liquidityUsd = 3_200.0,
            volume24hUsd = 400.0,
            fdvUsd = 90_000.0,
            topPoolDex = "raydium",
            topPoolAddress = "pool2",
            sourceLabel = "CoinGecko",
            fetchedAtMs = 1000L
        )
        val chain = OnChainMintTelemetry(
            mint = market.mint,
            ownerProgram = TokenRiskEngine.TOKEN_2022_PROGRAM,
            isToken2022 = true,
            decimals = 6,
            supplyRaw = "1000000000000",
            mintAuthority = "Auth11111111111111111111111111111111111111",
            freezeAuthority = "Auth11111111111111111111111111111111111111",
            top10HolderPct = 92.4,
            top1HolderPct = 55.0,
            largestAccountsCount = 10,
            rpcEndpointUsed = "https://api.mainnet-beta.solana.com"
        )
        val report = TokenRiskEngine.evaluate(market.mint, market, chain, nowMs = 1000L)
        assertEquals(RiskLevel.CRITICAL, report.riskLevel)
        assertTrue(report.score <= 20)
        assertTrue(report.flags.any { it.id == "MINT_AUTH_ACTIVE" })
        assertTrue(report.flags.any { it.id == "FREEZE_AUTH_ACTIVE" })
        assertTrue(report.flags.any { it.id == "TOP10_EXTREME" })
        assertTrue(report.flags.any { it.id == "LIQ_TINY" })
    }
}
