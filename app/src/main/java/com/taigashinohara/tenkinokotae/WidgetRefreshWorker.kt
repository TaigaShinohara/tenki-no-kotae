package com.taigashinohara.tenkinokotae

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import java.net.HttpURLConnection
import java.util.concurrent.TimeUnit

class WidgetRefreshWorker(context: Context, parameters: WorkerParameters) : Worker(context, parameters) {
    @Volatile private var connection: HttpURLConnection? = null

    override fun onStopped() {
        connection?.disconnect()
        super.onStopped()
    }

    override fun doWork(): Result {
        val ctx = applicationContext
        val prefs = ForecastStore.preferences(ctx)
        val city = ForecastStore.savedCity(prefs) ?: return Result.success()
        fun cancelled() = isStopped || ForecastStore.savedCity(prefs) != city || !installed(ctx)
        if (cancelled()) return Result.success()
        val success = try {
            refreshForecast(prefs, city, ::cancelled) { source ->
                val register = { conn: HttpURLConnection ->
                    connection = conn
                    if (cancelled()) conn.disconnect()
                }
                when (source) {
                    ForecastSource.PRIMARY -> WeatherApi.fetchText(city, ::cancelled, register)
                    ForecastSource.BACKUP -> MetApi.fetchText(city, ::cancelled, register)
                }
            }
        } finally {
            connection = null
        }
        if (cancelled()) return Result.success()
        TenkiWidgetProvider.requestUpdate(ctx)
        return if (success) Result.success() else Result.retry()
    }

    companion object {
        internal const val PERIODIC = "tenki-widget-periodic"
        internal const val IMMEDIATE = "tenki-widget-immediate"
        private val connected = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        internal fun refreshForecast(
            prefs: android.content.SharedPreferences, city: City,
            cancelled: () -> Boolean, clock: () -> Long = System::currentTimeMillis, fetch: (ForecastSource) -> String
        ): Boolean {
            val requestedAt = clock()
            var hasUsable = false
            for (source in ForecastSource.entries) {
                if (cancelled()) return false
                try {
                    val body = fetch(source)
                    if (cancelled()) return false
                    val fetchedAt = clock()
                    val target = ForecastTarget.widget(prefs, fetchedAt)
                    val record = ForecastStore.save(prefs, city, source, body, requestedAt, fetchedAt, target)
                    hasUsable = true
                    if (target.score(record.forecast) == target.completeScore) return true
                } catch (_: Exception) {
                    if (cancelled()) return false
                }
            }
            return hasUsable
        }

        internal fun installed(context: Context): Boolean = AppWidgetManager.getInstance(context)
            .getAppWidgetIds(ComponentName(context, TenkiWidgetProvider::class.java)).isNotEmpty()

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<WidgetRefreshWorker>(3, TimeUnit.HOURS)
                .setConstraints(connected).setInitialDelay(3, TimeUnit.HOURS)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.MINUTES).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP, request)
        }

        fun refresh(context: Context, replace: Boolean = false) {
            val request = OneTimeWorkRequestBuilder<WidgetRefreshWorker>().setConstraints(connected)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.MINUTES).build()
            WorkManager.getInstance(context).enqueueUniqueWork(IMMEDIATE,
                if (replace) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP, request)
        }

        fun cancel(context: Context) {
            val manager = WorkManager.getInstance(context)
            manager.cancelUniqueWork(PERIODIC)
            manager.cancelUniqueWork(IMMEDIATE)
        }
    }
}
