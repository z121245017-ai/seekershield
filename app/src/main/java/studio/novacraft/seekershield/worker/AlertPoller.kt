package studio.novacraft.seekershield.worker

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import studio.novacraft.seekershield.data.WatchlistCache
import studio.novacraft.seekershield.domain.MarketSnapshot
import studio.novacraft.seekershield.domain.PriceAlertEvaluator
import studio.novacraft.seekershield.domain.PriceAlertRule
import java.io.IOException

internal data class AlertCheck(
    val checked: Int,
    val missing: Int,
    val posted: Int,
    val failed: Int
) {
    fun message(): String = buildList {
        if (posted > 0) add("$posted live alert(s) triggered — check system notification tray!")
        if (missing > 0) add("Live data unavailable for $missing alert(s).")
        if (failed > 0) add("Could not post $failed notification(s). Check notification settings.")
        if (isEmpty()) {
            add(if (checked == 0) "Add an active alert first"
                else "Checked live CoinGecko prices: no thresholds crossed yet.")
        }
    }.joinToString(" ")
}

/** Only one foreground or background check at a time. No storage lock during network I/O. */
internal object AlertPoller {
    private val running = Mutex()

    suspend fun check(
        cache: WatchlistCache,
        fetch: suspend (String) -> MarketSnapshot?,
        post: (PriceAlertRule, MarketSnapshot) -> Boolean,
        cooldownMs: Long = PriceAlertEvaluator.DEFAULT_COOLDOWN_MS,
        now: () -> Long = System::currentTimeMillis
    ): AlertCheck? {
        if (!running.tryLock()) return null
        try {
            var checked = 0
            var missing = 0
            var posted = 0
            var failed = 0
            val active = cache.getAlerts().filter { it.enabled }.groupBy { it.mint }
            for ((mint, rules) in active) {
                currentCoroutineContext().ensureActive()
                val market = try {
                    fetch(mint)
                } catch (_: IOException) {
                    null
                }
                for (rule in rules) {
                    currentCoroutineContext().ensureActive()
                    // Recheck after fetching. Never restore removed/edited rules from the old snapshot.
                    cache.updateAlerts { latest ->
                        if (rule !in latest) return@updateAlerts latest
                        if (market == null || PriceAlertEvaluator.valueFor(rule, market) == null) {
                            missing++
                            return@updateAlerts latest
                        }
                        checked++
                        val time = now()
                        if (!PriceAlertEvaluator.shouldTrigger(rule, market, time, cooldownMs)) {
                            return@updateAlerts latest
                        }
                        val sent = try {
                            post(rule, market)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: RuntimeException) {
                            false
                        }
                        if (!sent) {
                            failed++
                            return@updateAlerts latest
                        }
                        posted++
                        latest.map { if (it == rule) rule.copy(lastTriggeredAtMs = time) else it }
                    }
                }
            }
            return AlertCheck(checked, missing, posted, failed)
        } finally {
            running.unlock()
        }
    }
}
