package studio.novacraft.seekershield.worker

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import studio.novacraft.seekershield.MainActivity
import studio.novacraft.seekershield.data.CoinGeckoClient
import studio.novacraft.seekershield.data.WatchlistStore
import studio.novacraft.seekershield.domain.PriceAlertEvaluator
import java.util.concurrent.TimeUnit

class PriceAlertWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        check(applicationContext, PriceAlertEvaluator.DEFAULT_COOLDOWN_MS)
        return Result.success()
    }

    companion object {
        const val CHANNEL_ID = "seekershield_price_alerts"
        private const val WORK_NAME = "seekershield_periodic_alert_check"

        suspend fun checkNow(context: Context): String =
            check(context, cooldownMs = 0L)?.message() ?: "An alert check is already in progress."

        private suspend fun check(context: Context, cooldownMs: Long): AlertCheck? = withContext(Dispatchers.IO) {
            val store = WatchlistStore(context)
            val client = CoinGeckoClient()
            val apiKey = store.getCoinGeckoApiKey()
            AlertPoller.check(
                cache = store.cache,
                fetch = { mint -> client.fetchSolanaToken(mint, apiKey) },
                post = { rule, market ->
                    val body = PriceAlertEvaluator.describeTrigger(rule, market)
                    postAlertNotification(context, rule.id.hashCode(), rule.symbol, body, rule.mint)
                },
                cooldownMs = cooldownMs
            )
        }

        fun schedule(context: Context) {
            ensureChannel(context)
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val req = PeriodicWorkRequestBuilder<PriceAlertWorker>(15, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                req
            )
        }

        fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "SeekerShield Token Alerts",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Real-time Solana price and liquidity alerts powered by CoinGecko Onchain API"
                }
                nm.createNotificationChannel(channel)
            }
        }

        private fun postAlertNotification(
            context: Context,
            notificationId: Int,
            symbol: String,
            body: String,
            mint: String
        ): Boolean {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) return false
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (!nm.areNotificationsEnabled()) return false
            ensureChannel(context)
            if (nm.getNotificationChannel(CHANNEL_ID)?.importance == NotificationManager.IMPORTANCE_NONE) return false
            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                data = Uri.parse("seekershield://token/$mint")
            }
            val openPi = PendingIntent.getActivity(
                context,
                notificationId,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val swapIntent = Intent(
                Intent.ACTION_VIEW,
                Uri.parse("https://jup.ag/swap/SOL-$mint")
            )
            val swapPi = PendingIntent.getActivity(
                context,
                notificationId + 1,
                swapIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val notif = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("SeekerShield Alert: $symbol")
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(openPi)
                .addAction(0, "One-Tap Swap", swapPi)
                .build()

            nm.notify(notificationId, notif)
            return true
        }
    }
}
