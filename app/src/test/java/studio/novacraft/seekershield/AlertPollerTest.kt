package studio.novacraft.seekershield

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import studio.novacraft.seekershield.data.WatchlistCache
import studio.novacraft.seekershield.domain.AlertCondition
import studio.novacraft.seekershield.domain.MarketSnapshot
import studio.novacraft.seekershield.domain.PriceAlertEvaluator
import studio.novacraft.seekershield.domain.PriceAlertRule
import studio.novacraft.seekershield.domain.SolanaPresets
import studio.novacraft.seekershield.worker.AlertCheck
import studio.novacraft.seekershield.worker.AlertPoller
import java.net.SocketTimeoutException

class AlertPollerTest {
    private val data = mutableMapOf<String, String>()
    private fun reopen() = WatchlistCache({ data[it] }, { key, value -> data[key] = value })
    private val cache = reopen()
    private val mint = SolanaPresets.featured[0].mint
    private val other = SolanaPresets.featured[1].mint
    private val rule = PriceAlertRule("first", mint, "JUP", AlertCondition.PRICE_ABOVE, 1.0)
    private val otherRule = rule.copy(id = "second", mint = other)
    private val market = MarketSnapshot(mint, "JUP", "Jupiter", 1.0, null, 30.0, null, null,
        null, null, "fixture", 100L)
    private val posted = mutableListOf<String>()
    private fun send(alert: PriceAlertRule, snapshot: MarketSnapshot): Boolean {
        assertEquals(alert.mint, snapshot.mint)
        return posted.add(alert.id)
    }

    @Test fun inactiveRulesDoNotFetchOrPost() = runBlocking {
        cache.updateAlerts { listOf(rule.copy(enabled = false)) }
        val result = AlertPoller.check(cache, { error("unexpected fetch") }, ::send)!!
        assertTrue(result.message().contains("active alert"))
        assertTrue(posted.isEmpty())
    }

    @Test fun oneQuotePerMintAcrossConditions() = runBlocking {
        val liquidity = rule.copy(id = "liq", condition = AlertCondition.LIQUIDITY_BELOW, threshold = 30.0)
        cache.updateAlerts { listOf(rule, liquidity, otherRule.copy(enabled = false)) }
        val fetched = mutableListOf<String>()
        val result = AlertPoller.check(cache, { fetched.add(it); market }, ::send, now = { 500L })
        assertEquals(listOf(mint), fetched)
        assertEquals(listOf(rule.id, liquidity.id), posted)
        assertEquals(AlertCheck(2, 0, 2, 0), result)
        assertEquals(listOf(500L, 500L, 0L), reopen().getAlerts().map { it.lastTriggeredAtMs })
    }

    @Test fun timeoutDoesNotBlockAnotherMint() = runBlocking {
        cache.updateAlerts { listOf(rule, otherRule) }
        val result = AlertPoller.check(cache, { address ->
            if (address == mint) throw SocketTimeoutException()
            market.copy(mint = other)
        }, ::send, now = { 800L })!!
        assertEquals(AlertCheck(1, 1, 1, 0), result)
        assertTrue(result.message().contains("unavailable"))
        assertEquals(listOf(0L, 800L), cache.getAlerts().map { it.lastTriggeredAtMs })
    }

    @Test fun unavailableDataIsDistinctFromNoCrossing() = runBlocking {
        cache.updateAlerts { listOf(rule) }
        for (snapshot in listOf(null, market.copy(priceUsd = null), market.copy(mint = other))) {
            val result = AlertPoller.check(cache, { snapshot }, ::send)!!
            assertEquals(AlertCheck(0, 1, 0, 0), result)
            assertFalse(result.message().contains("no thresholds"))
        }
        val below = AlertPoller.check(cache, { market.copy(priceUsd = 0.5) }, ::send)!!
        assertTrue(below.message().contains("no thresholds"))
        assertTrue(posted.isEmpty())
    }

    @Test fun cancelledBatchReleasesLockAndKeepsEarlierReceipts() = runBlocking {
        cache.updateAlerts { listOf(rule, otherRule) }
        val job = launch(start = CoroutineStart.UNDISPATCHED) {
            AlertPoller.check(cache, { address ->
                if (address == mint) market else awaitCancellation()
            }, ::send, now = { 1000L })
        }
        assertTrue(job.isActive)
        assertNull(AlertPoller.check(reopen(), { error("duplicate fetch") }, ::send, cooldownMs = 0))
        job.cancelAndJoin()
        assertEquals(listOf(1000L, 0L), reopen().getAlerts().map { it.lastTriggeredAtMs })
        val retry = AlertPoller.check(reopen(), { market.copy(mint = it) }, ::send, now = { 1001L })
        assertEquals(AlertCheck(2, 0, 1, 0), retry)
        assertEquals(listOf(rule.id, otherRule.id), posted)
    }

    @Test fun staleFetchCannotRevertConcurrentEditsOrNotifyDeletedRules() = runBlocking {
        val disabled = rule.copy(id = "disabled")
        val edited = rule.copy(id = "edited")
        cache.updateAlerts { listOf(rule, disabled, edited) }
        val latest = listOf(disabled.copy(enabled = false), edited.copy(threshold = 0.5), otherRule)
        AlertPoller.check(cache, {
            reopen().updateAlerts { latest }
            market
        }, ::send)
        assertEquals(latest, cache.getAlerts())
        assertTrue(posted.isEmpty())
    }

    @Test fun notificationFailuresDoNotStartCooldownOrAbortBatch() = runBlocking {
        val denied = rule.copy(id = "denied")
        val blocked = rule.copy(id = "blocked")
        cache.updateAlerts { listOf(denied, blocked, rule) }
        val result = AlertPoller.check(cache, { market }, { alert, snapshot ->
            when (alert.id) {
                denied.id -> throw SecurityException("permission denied")
                blocked.id -> false
                else -> send(alert, snapshot)
            }
        }, now = { 1000L })!!
        assertEquals(AlertCheck(3, 0, 1, 2), result)
        assertTrue(result.message().contains("Could not post"))
        assertEquals(listOf(0L, 0L, 1000L), reopen().getAlerts().map { it.lastTriggeredAtMs })
        AlertPoller.check(reopen(), { market }, ::send, now = { 1001L })
        assertEquals(listOf(rule.id, denied.id, blocked.id), posted)
    }

    @Test fun restoredCooldownExpiresAtBoundaryAndManualCheckCanBypassIt() = runBlocking {
        cache.updateAlerts { listOf(rule.copy(lastTriggeredAtMs = 1000L)) }
        val expiry = 1000L + PriceAlertEvaluator.DEFAULT_COOLDOWN_MS
        AlertPoller.check(reopen(), { market }, ::send, now = { expiry - 1 })
        assertTrue(posted.isEmpty())
        AlertPoller.check(reopen(), { market }, ::send, now = { expiry })
        assertEquals(listOf(rule.id), posted)
        AlertPoller.check(reopen(), { market }, ::send, cooldownMs = 0L, now = { expiry + 1 })
        assertEquals(listOf(rule.id, rule.id), posted)
        assertEquals(expiry + 1, cache.getAlerts().single().lastTriggeredAtMs)
    }

    @Test fun cancellationDuringPostDoesNotConsumeCooldownOrLockOutNextRun() {
        cache.updateAlerts { listOf(rule) }
        assertThrows(CancellationException::class.java) {
            runBlocking {
                AlertPoller.check(cache, { market }, { _, _ -> throw CancellationException("stopped") })
            }
        }
        assertEquals(0L, reopen().getAlerts().single().lastTriggeredAtMs)
        val retry = runBlocking { AlertPoller.check(reopen(), { market }, ::send, now = { 900L }) }
        assertEquals(AlertCheck(1, 0, 1, 0), retry)
        assertEquals(900L, cache.getAlerts().single().lastTriggeredAtMs)
    }

    @Test fun missingAndNonTriggeringChecksLeaveSavedBytesUntouched() = runBlocking {
        cache.updateAlerts { listOf(rule) }
        val readOnly = WatchlistCache({ data[it] }, { _, _ -> error("unexpected write") })
        AlertPoller.check(readOnly, { null }, ::send)
        AlertPoller.check(readOnly, { market.copy(priceUsd = 0.2) }, ::send)
        assertTrue(posted.isEmpty())
    }
}
