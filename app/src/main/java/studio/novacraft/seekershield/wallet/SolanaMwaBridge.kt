package studio.novacraft.seekershield.wallet

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Base64
import java.security.SecureRandom

data class MwaDiscoveryResult(
    val mwaWalletInstalled: Boolean,
    val resolvedPackageCount: Int,
    val statusText: String
)

object SolanaMwaBridge {
    private const val SOL_MINT = "So11111111111111111111111111111111111111112"

    fun discoverLocalWallets(context: Context): MwaDiscoveryResult {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("solana-wallet://v1/associate/local"))
        val resolved = context.packageManager.queryIntentActivities(intent, 0)
        return if (resolved.isNotEmpty()) {
            MwaDiscoveryResult(
                mwaWalletInstalled = true,
                resolvedPackageCount = resolved.size,
                statusText = "${resolved.size} Solana MWA Wallet(s) detected (Seeker Seed Vault / Phantom / Solflare)"
            )
        } else {
            MwaDiscoveryResult(
                mwaWalletInstalled = false,
                resolvedPackageCount = 0,
                statusText = "No local MWA wallet app installed — Read-Only Mainnet Mode active"
            )
        }
    }

    fun launchMwaAssociateIntent(context: Context): Boolean {
        val tokenBytes = ByteArray(32)
        SecureRandom().nextBytes(tokenBytes)
        val associationToken = Base64.encodeToString(
            tokenBytes,
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
        )
        val mwaUri = Uri.parse(
            "solana-wallet://v1/associate/local?association=$associationToken&port=49152&v=v1"
        )
        val intent = Intent(Intent.ACTION_VIEW, mwaUri).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun buildJupiterSwapUrl(outputMint: String, inputMint: String = SOL_MINT): String {
        val cleanIn = if (outputMint == SOL_MINT) "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v" else inputMint
        return "https://jup.ag/swap/$cleanIn-$outputMint"
    }

    fun openJupiterSwap(context: Context, outputMint: String): Boolean {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(buildJupiterSwapUrl(outputMint))).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }
}
