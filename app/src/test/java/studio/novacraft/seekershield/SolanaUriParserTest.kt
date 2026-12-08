package studio.novacraft.seekershield

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import studio.novacraft.seekershield.domain.SolanaUriParser

class SolanaUriParserTest {
    private val jupMint = "JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN"
    private val pyusdMint = "2b1kV6DkPAnxd5ixfnxCpjxmKwqjjaYmCZfHsFu24GXo"

    @Test
    fun parsesRawSolanaMint() {
        val res = SolanaUriParser.parse(jupMint)
        assertNotNull(res)
        assertEquals(jupMint, res!!.mint)
        assertEquals("Raw Solana Mint", res.sourceFormat)
    }

    @Test
    fun parsesSolanaPaySplTokenQr() {
        val uri = "solana:FthpYqxuxLmCoRQh88Bv7t5HFr4K2NDZ1cXLL9foTMkj?spl-token=$pyusdMint&amount=25.5&label=SeekerDemo"
        val res = SolanaUriParser.parse(uri)
        assertNotNull(res)
        assertEquals(pyusdMint, res!!.mint)
        assertEquals("Solana Pay SPL-Token QR", res.sourceFormat)
        assertEquals("SeekerDemo", res.label)
        assertEquals(25.5, res.suggestedAmount!!, 1e-6)
    }

    @Test
    fun parsesJupiterAndDexScreenerUrls() {
        val jup = SolanaUriParser.parse("https://jup.ag/swap/SOL-$jupMint")
        assertNotNull(jup)
        assertEquals(jupMint, jup!!.mint)

        val dex = SolanaUriParser.parse("https://dexscreener.com/solana/$pyusdMint")
        assertNotNull(dex)
        assertEquals(pyusdMint, dex!!.mint)
    }

    @Test
    fun rejectsEmptyAndInvalidText() {
        assertNull(SolanaUriParser.parse(""))
        assertNull(SolanaUriParser.parse("not-a-solana-address-0OIl"))
    }
}
