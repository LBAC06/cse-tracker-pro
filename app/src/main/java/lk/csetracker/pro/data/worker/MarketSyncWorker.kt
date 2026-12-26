package lk.csetracker.pro.data.worker

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import lk.csetracker.pro.CseTrackerApp
import lk.csetracker.pro.domain.model.AppResult
import lk.csetracker.pro.domain.time.ColomboTime
import java.util.concurrent.TimeUnit

class MarketSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? CseTrackerApp ?: return Result.failure()
        val repo = app.container.repository
        val settings = app.container.settingsRepository.getSettings()
        val now = ColomboTime.now()
        val closedDate = app.container.settingsRepository.getClosedSessionDate()
        val needClose = ColomboTime.isCloseWindow(now) && closedDate != now.toLocalDate().toString()
        val hasSnapshot = app.container.database.quoteCacheDao().getLatestFetchTime() != null

        // Respect battery & exchange hours: skip off-hours polls once we already have today's snapshot
        if (!ColomboTime.isMarketOpen(now) && hasSnapshot && !needClose) {
            return Result.success()
        }

        return when (repo.refreshQuotesAndEvaluateAlerts(postNotifications = settings.notifyEnabled)) {
            is AppResult.Success -> Result.success()
            is AppResult.Error -> Result.retry()
        }
    }

    companion object {
        private const val WORK_NAME = "cse_market_sync_periodic"

        fun schedule(context: Context, enabled: Boolean, intervalMinutes: Int) {
            val wm = WorkManager.getInstance(context)
            if (!enabled) {
                wm.cancelUniqueWork(WORK_NAME)
                return
            }
            val safeInterval = intervalMinutes.coerceIn(15, 120).toLong()
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = PeriodicWorkRequestBuilder<MarketSyncWorker>(safeInterval, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .build()
            wm.enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request
            )
        }
    }
}
