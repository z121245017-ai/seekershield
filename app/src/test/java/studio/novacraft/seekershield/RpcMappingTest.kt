package studio.novacraft.seekershield

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import studio.novacraft.seekershield.data.SolanaRpcClient
import studio.novacraft.seekershield.domain.TokenRiskEngine

internal fun mintAccount(
    supply: String = "1000",
    program: String = "TokenkegQfeZyiNwAJbNbGKPFXCWuBvf9Ss623VQ5DA",
    type: String = "mint",
    decimals: Int = 6
) = JSONObject("""
    {"result":{"value":{"owner":"$program","data":{"parsed":{"type":"$type","info":{
        "supply":"$supply","decimals":$decimals,"mintAuthority":null,"freezeAuthority":"issuer"
    }}}}}}
""")

internal fun holders(vararg amounts: String): JSONObject {
    val rows = JSONArray()
    for (amount in amounts) rows.put(JSONObject().put("amount", amount))
    return JSONObject().put("result", JSONObject().put("value", rows))
}

class RpcMappingTest {
    private fun parse(account: JSONObject, largest: JSONObject? = null) =
        SolanaRpcClient.parseTelemetry("mint", account, largest, "offline")

    @Test
    fun bothTokenProgramsPreserveExplicitAuthorities() {
        val classic = parse(mintAccount())!!
        assertFalse(classic.isToken2022)
        assertNull(classic.mintAuthority)
        assertEquals("issuer", classic.freezeAuthority)
        assertEquals("offline", classic.rpcEndpointUsed)
        val extended = parse(mintAccount(program = TokenRiskEngine.TOKEN_2022_PROGRAM, decimals = 0))!!
        assertTrue(extended.isToken2022)
        assertEquals(0, extended.decimals)
    }

    @Test
    fun unknownOwnerWrongAccountTypeAndRpcErrorsAreNotMints() {
        assertNull(parse(JSONObject("""{"result":{"value":null}}""")))
        assertNull(parse(mintAccount(program = "other")))
        assertNull(parse(mintAccount(type = "account")))
        assertNull(parse(mintAccount().put("error", JSONObject())))
    }

    @Test
    fun missingAuthorityIsNotEvidenceOfRevocation() {
        for (field in listOf("mintAuthority", "freezeAuthority")) {
            val account = mintAccount()
            val info = account.getJSONObject("result").getJSONObject("value").getJSONObject("data")
                .getJSONObject("parsed").getJSONObject("info")
            info.remove(field)
            assertNull(parse(account))
            for (bad in listOf("", " ", "null", false, 42)) {
                info.put(field, bad)
                assertNull(parse(account))
            }
        }
    }

    @Test
    fun unsignedRawUnitsAndDecimalsHaveBounds() {
        assertNull(parse(mintAccount(decimals = -1)))
        assertNull(parse(mintAccount(decimals = 256)))
        for (bad in listOf("", "-1", "0.5", "1e7", "1e99999999", "18446744073709551616")) {
            assertNull(bad, parse(mintAccount(supply = bad)))
        }
    }

    @Test
    fun u64SupplyIsSummedBeforeConvertingToPercent() {
        val supply = "18446744073709551615"
        val telemetry = parse(mintAccount(supply), holders("9223372036854775807", "9223372036854775808"))!!
        assertEquals(supply, telemetry.supplyRaw)
        assertEquals(2, telemetry.largestAccountsCount)
        assertEquals(100.0, telemetry.top10HolderPct!!, 0.0)
        assertEquals(50.0, telemetry.top1HolderPct!!, 0.0)
    }

    @Test
    fun oneUnitInHugeSupplyIsStillVisible() {
        val telemetry = parse(mintAccount("10000000000000000000"), holders("1"))!!
        assertEquals(1e-17, telemetry.top10HolderPct!!, 0.0)
    }

    @Test
    fun unorderedRowsUseTenLargestAndPreserveTotalCount() {
        val rows = (1..12).map { it.toString() }.toTypedArray()
        val telemetry = parse(mintAccount(), holders(*rows))!!
        assertEquals(12, telemetry.largestAccountsCount)
        assertEquals(7.5, telemetry.top10HolderPct!!, 0.0)
        assertEquals(1.2, telemetry.top1HolderPct!!, 0.0)
    }

    @Test
    fun unknownOrDamagedHolderDataCannotClaimZeroConcentration() {
        for (response in listOf(
            null, holders(), holders("150", "-2"), holders("0.1"), holders("1e10"), holders("900", "101"),
            holders("100").put("error", "unavailable"), JSONObject("""{"result":{"value":[null]}}""")
        )) {
            val telemetry = parse(mintAccount(), response)!!
            assertEquals("issuer", telemetry.freezeAuthority)
            assertNull(telemetry.top10HolderPct)
            assertNull(telemetry.top1HolderPct)
            assertEquals(0, telemetry.largestAccountsCount)
        }
    }

    @Test
    fun zeroSupplyNeverDividesByZero() {
        val telemetry = parse(mintAccount("0"), holders("0"))!!
        assertEquals("0", telemetry.supplyRaw)
        assertNull(telemetry.top10HolderPct)
        assertNull(telemetry.top1HolderPct)
    }

    @Test
    fun repeatedAccountsAndAllZeroBalancesAreUnknownForPositiveSupply() {
        val duplicate = holders("300", "300")
        val rows = duplicate.getJSONObject("result").getJSONArray("value")
        for (i in 0..1) rows.getJSONObject(i).put("address", "same")
        assertNull(parse(mintAccount(), duplicate)!!.top10HolderPct)
        assertNull(parse(mintAccount(), holders("0", "0"))!!.top10HolderPct)
    }
}
