package studio.novacraft.seekershield

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import studio.novacraft.seekershield.domain.SolanaPresets
import studio.novacraft.seekershield.domain.SolanaUriParser
import studio.novacraft.seekershield.wallet.SolanaMwaBridge

class ScanTargetBoundaryTest {
    private val input = SolanaPresets.featured.first().mint
    private val output = SolanaPresets.featured.last().mint

    @Test fun generatedSwapLinksRoundTripIncludingWrappedSol() {
        val sol = "So11111111111111111111111111111111111111112"
        for (mint in listOf(input, output, sol)) {
            val link = SolanaMwaBridge.buildJupiterSwapUrl(mint)
            assertEquals(mint, SolanaUriParser.parse(link)?.mint)
        }
    }

    @Test fun bothSwapSeparatorsChooseTheOutputBeforeAnInputHint() {
        for (separator in listOf("-", "_")) {
            val prefix = "https://jup.ag/swap/$input$separator"
            assertEquals(output, SolanaUriParser.parse("$prefix$output?inputMint=$input")?.mint)
            assertNull(SolanaUriParser.parse("${prefix}broken"))
            assertNull(SolanaUriParser.parse(prefix))
        }
    }

    @Test fun pastedPaymentAndSwapKeepTheirStructuredTargets() {
        assertEquals(output, SolanaUriParser.parse("Pay solana:$input?spl-token=$output")?.mint)
        assertEquals(output, SolanaUriParser.parse("Link: https://jup.ag/swap/$input-$output")?.mint)
        assertNull(SolanaUriParser.parse("Pay solana:$input?spl-token=bad"))
    }

    @Test fun transactionRequestsAndSignaturesAreNotMints() {
        assertNull(SolanaUriParser.parse("solana:https%3A%2F%2Fexample.org%2Fpay%3Fmint%3D$output"))
        assertNull(SolanaUriParser.parse("https://explorer.solana.com/tx/$input$output"))
        assertNull(SolanaUriParser.parse("https://explorer.solana.com/tx/$input"))
        assertNull(SolanaUriParser.parse("https://solscan.io/tx/$input?address=$output"))
    }

    @Test fun brokenEncodingCannotTurnAnInvalidTokenKeyIntoAPaymentToTheRecipient() {
        for (field in listOf("spl%FF-token", "spl%00-token", "%20spl-token", "spl-token%20")) {
            assertNull(field, SolanaUriParser.parse("solana:$input?$field=$output"))
        }
    }
}
