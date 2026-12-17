package com.alishahabi.kokua.work

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.alishahabi.kokua.KokuaApp
import com.alishahabi.kokua.data.AutomationItem
import java.util.concurrent.TimeUnit

/**
 * Fast path: runs ~20s after the latest notification/text burst, analyses the batch in one
 * lightweight call, and — only if it matters — writes a proactive message into the chat.
 */
class ProactiveWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as? KokuaApp ?: return Result.success()
        val c = app.container
        runCatching { c.syncSms() }
        val result = c.runProactiveCheck()
        runCatching { c.refreshCaptureStatus() }
        // Transient model/network failures retry with WorkManager backoff while items are fresh.
        return if (result.error != null) Result.retry() else Result.success()
    }
}

/**
 * Slow path (every 15 min, only when network is available):
 *  1. sync new SMS into the local index (if permission is granted)
 *  2. scan unprocessed notifications/SMS into long-term memory (one cheap LLM call when needed)
 *  3. embed any memories missing vectors, compact old chat turns if needed
 * With no new data and nothing to embed, no network call is made.
 */
class MemoryWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as? KokuaApp ?: return Result.success()
        val c = app.container
        runCatching { c.syncSms() }
        runCatching { c.memoryEngine.embedMissing() }
        val state = c.settings.state.value
        if (state.autoMemory && !state.demoMode && state.hasApiKey) {
            runCatching { c.memoryEngine.runScan() }
        }
        runCatching { c.memoryEngine.maybeCompact() }
        runCatching { c.runProactiveCheck() }
        runCatching { c.refreshCaptureStatus() }
        return Result.success()
    }
}

/**
 * Delivers a scheduled message ("send me hi at 8 PM") into the chat, records it in Activity and
 * posts a native notification; daily schedules are re-enqueued for the next day.
 */
class AutomationWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as? KokuaApp ?: return Result.success()
        val id = inputData.getString(WorkScheduler.AUTOMATION_ID_KEY) ?: return Result.success()
        runCatching { app.container.deliverAutomation(id) }
            .onFailure { return Result.retry() }
        return Result.success()
    }
}

object WorkScheduler {
    const val AUTOMATION_ID_KEY = "automation_id"
    private const val AUTOMATION_TAG = "kokua-automation"
    private const val AUTOMATION_WORK_PREFIX = "kokua-automation-"
    private const val PERIODIC_WORK = "kokua-memory-periodic"
    private const val ONE_SHOT_WORK = "kokua-memory-now"
    private const val PROACTIVE_WORK = "kokua-proactive"

    private val networkConstraints = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .build()

    fun schedulePeriodic(context: Context) {
        val request = PeriodicWorkRequestBuilder<MemoryWorker>(15, TimeUnit.MINUTES)
            .setConstraints(networkConstraints)
            .build()
        runCatching {
            WorkManager.getInstance(context.applicationContext)
                .enqueueUniquePeriodicWork(PERIODIC_WORK, ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }

    /** Debounced one-off memory run, safe to call often (at most one pending request). */
    fun enqueueMemoryScan(context: Context, delaySeconds: Long = 12) {
        val request = OneTimeWorkRequestBuilder<MemoryWorker>()
            .setInitialDelay(delaySeconds, TimeUnit.SECONDS)
            .setConstraints(networkConstraints)
            .build()
        runCatching {
            WorkManager.getInstance(context.applicationContext)
                .enqueueUniqueWork(ONE_SHOT_WORK, ExistingWorkPolicy.KEEP, request)
        }
    }

    /**
     * One pending proactive check at a time. KEEP (not REPLACE) means a burst of notifications
     * cannot postpone the check forever — later items are included when it runs.
     */
    fun enqueueProactiveCheck(context: Context, delaySeconds: Long = 20) {
        val request = OneTimeWorkRequestBuilder<ProactiveWorker>()
            .setInitialDelay(delaySeconds, TimeUnit.SECONDS)
            .setConstraints(networkConstraints)
            .build()
        runCatching {
            WorkManager.getInstance(context.applicationContext)
                .enqueueUniqueWork(PROACTIVE_WORK, ExistingWorkPolicy.KEEP, request)
        }
    }

    /**
     * Re-syncs WorkManager with the persisted automations: cancels previously scheduled
     * automation work and enqueues one unique one-time request per pending item (delay until its
     * trigger time). Safe to call often (on app start, after scheduling/cancelling/delivering).
     */
    fun syncAutomations(context: Context, automations: List<AutomationItem>) {
        val wm = runCatching { WorkManager.getInstance(context.applicationContext) }.getOrNull() ?: return
        val now = System.currentTimeMillis()
        runCatching { wm.cancelAllWorkByTag(AUTOMATION_TAG) }
        automations.filter { it.status == "pending" }.forEach { item ->
            val delay = (item.triggerAt - now).coerceAtLeast(0L)
            val request = OneTimeWorkRequestBuilder<AutomationWorker>()
                .setInitialDelay(delay, TimeUnit.MILLISECONDS)
                .setInputData(workDataOf(AUTOMATION_ID_KEY to item.id))
                .addTag(AUTOMATION_TAG)
                .build()
            runCatching {
                wm.enqueueUniqueWork(AUTOMATION_WORK_PREFIX + item.id, ExistingWorkPolicy.REPLACE, request)
            }
        }
    }
}
