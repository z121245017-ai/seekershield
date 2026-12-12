package studio.novacraft.seekershield

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import studio.novacraft.seekershield.camera.QrScanGate
import studio.novacraft.seekershield.domain.SolanaPresets
import studio.novacraft.seekershield.domain.SolanaUriParser

class SolanaScanTest {
    private val input = "JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN"
    private val output = "2b1kV6DkPAnxd5ixfnxCpjxmKwqjjaYmCZfHsFu24GXo"

    @Test
    fun allFeaturedTokensRemainScannableWithClipboardWhitespace() {
        for (preset in SolanaPresets.featured) {
            assertEquals(preset.symbol, preset.mint, SolanaUriParser.parse(" \n${preset.mint}\t")?.mint)
        }
    }

    @Test
    fun leadingBase58ZerosCountAsBytes() {
        assertTrue(SolanaUriParser.isValidBase58Address("1".repeat(32)))
        assertTrue(SolanaUriParser.isValidBase58Address("1".repeat(31) + "2"))
        assertFalse(SolanaUriParser.isValidBase58Address("1".repeat(33)))
        assertFalse(SolanaUriParser.isValidBase58Address("2".repeat(32)))
        assertFalse(SolanaUriParser.isValidBase58Address("z".repeat(44)))
    }

    @Test
    fun neverTruncatesSignaturesOrInvalidWordsToAnAddress() {
        for (bad in listOf("$output$output", "${output}x", "0$output", "${output}O", "${output}I", "${output}l")) {
            assertNull(bad, SolanaUriParser.parse(bad))
        }
    }

    @Test
    fun pastedTextSkipsWrongByteLengthsAndFindsFirstCompleteAddress() {
        val text = "bad: ${"2".repeat(32)} 代币（$input），next: $output"
        assertEquals(input, SolanaUriParser.parse(text)?.mint)
    }

    @Test
    fun rejectsOversizedPasteBeforeParsingItsQuery() {
        assertNull(SolanaUriParser.parse("solana:$input?label=" + "a".repeat(20_000)))
    }

    @Test
    fun solanaPayDecodesUtf8AndKeepsRepeatedReferences() {
        val parsed = SolanaUriParser.parse(
            "SOLANA:$input?SPL%2Dtoken=$output&label=%E6%B5%8B%E8%AF%95+%26+Co%3D1" +
                "&reference=$input&reference=$output&amount=0.0000000010"
        )!!
        assertEquals(output, parsed.mint)
        assertEquals("测试 & Co=1", parsed.label)
        assertEquals(1e-9, parsed.suggestedAmount!!, 0.0)
    }

    @Test
    fun nativePaymentWithoutTokenUsesTheRecipient() {
        val parsed = SolanaUriParser.parse("solana:$input?amount=1&label=+++")!!
        assertEquals(input, parsed.mint)
        assertEquals("Solana Pay URI", parsed.sourceFormat)
        assertEquals(1.0, parsed.suggestedAmount!!, 0.0)
        assertNull(parsed.label)
    }

    @Test
    fun invalidExplicitTokenCannotBecomeARecipientScan() {
        val fields = listOf("spl-token", "spl-token=", "spl-token=bad", "spl-token=%20$output", "spl-token=%ZZ")
        for (field in fields) {
            assertNull(field, SolanaUriParser.parse("solana:$input?$field"))
        }
    }

    @Test
    fun rejectsMissingRecipientsAndAmbiguousPaymentFields() {
        assertNull(SolanaUriParser.parse("solana:?spl-token=$output"))
        assertNull(SolanaUriParser.parse("solana:bad?spl-token=$output"))
        assertNull(SolanaUriParser.parse("solana:$input?spl-token=$output&SPL-TOKEN=$input"))
        assertNull(SolanaUriParser.parse("solana:$input?amount=2&amount=100"))
        assertNull(SolanaUriParser.parse("solana:$input?label=%"))
    }

    @Test
    fun doesNotDisplayInvalidOrLossySuggestedAmounts() {
        for (raw in listOf("NaN", "Infinity", "-1", "0", "0x1.0p1", "1e999", "9007199254740993", "9".repeat(400))) {
            val parsed = SolanaUriParser.parse("solana:$input?amount=$raw")!!
            assertEquals(input, parsed.mint)
            assertNull(raw, parsed.suggestedAmount)
        }
    }

    @Test
    fun outputMintWinsOverInputAndPathRegardlessOfCasingOrOrder() {
        val parsed = SolanaUriParser.parse("https://JUP.AG/swap/$input?inputMint=$input&OuTpUtMiNt=$output")!!
        assertEquals(output, parsed.mint)
        assertEquals("URL Query (jup.ag)", parsed.sourceFormat)
    }

    @Test
    fun supportsQueryAliasesAndTwoTokenSwapPaths() {
        for (key in listOf("inputMint", "token", "mint", "address")) {
            assertEquals(key, input, SolanaUriParser.parse("https://example.test/?$key=$input")?.mint)
        }
        assertEquals(output, SolanaUriParser.parse("https://jup.ag/swap/$input-$output")?.mint)
    }

    @Test
    fun malformedSwapOutputCannotSelectTheInputMint() {
        assertNull(SolanaUriParser.parse("https://jup.ag/swap/$input-bad"))
        assertEquals(output, SolanaUriParser.parse("https://jup.ag/swap/SOL-$output/?inputMint=$input")?.mint)
    }

    @Test
    fun malformedStructuredUrlsCannotFallThroughToEmbeddedAddressExtraction() {
        val urls = listOf(
            "https://jup.ag/swap?inputMint=$input&outputMint=bad",
            "https://jup.ag/swap?outputMint=$output&outputMint=$input",
            "https://jup.ag/swap/$input?bad=%GG",
            "https:///$input",
            "https://example.test/?ref=$input",
            "https://example.test/tx/$output$output"
        )
        for (url in urls) assertNull(url, SolanaUriParser.parse(url))
    }

    @Test
    fun invalidFrameReportsOnceWithoutLockingTheNextScan() {
        val gate = QrScanGate()
        assertFalse(gate.shouldEmit("  "))
        assertTrue(gate.shouldEmit("bad"))
        assertFalse(gate.shouldEmit("bad"))
        assertTrue(gate.shouldEmit("solana:$input?spl-token=bad"))
        assertTrue(gate.shouldEmit(output))
        assertFalse(gate.shouldEmit(output))
        assertFalse(gate.shouldEmit(input))
        assertTrue(QrScanGate().shouldEmit(input))
    }
}
