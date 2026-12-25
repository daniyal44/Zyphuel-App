package com.example.worker

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.*
import com.example.data.AppDatabase
import com.example.data.NotificationEntity
import com.example.data.AuthorizedFuelPriceService
import com.example.security.SecureStorageManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.stateIn
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt
import kotlin.math.abs

class FuelPriceWorker(
    private val appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        try {
            val sharedPrefs = appContext.getSharedPreferences(AuthorizedFuelPriceService.PREFS_NAME, Context.MODE_PRIVATE)
            sharedPrefs.edit()
                .putLong(AuthorizedFuelPriceService.KEY_LAST_ATTEMPT, System.currentTimeMillis())
                .apply()

            // Last successfully synced prices. These remain the source of truth offline.
            val cached = AuthorizedFuelPriceService.readCachedPrices(sharedPrefs)
            val oldPetrol = cached?.petrol
                ?: sharedPrefs.getFloat(AuthorizedFuelPriceService.KEY_PETROL, AuthorizedFuelPriceService.VERIFIED_PETROL_PRICE)
            val oldDiesel = cached?.diesel
                ?: sharedPrefs.getFloat(AuthorizedFuelPriceService.KEY_DIESEL, AuthorizedFuelPriceService.VERIFIED_DIESEL_PRICE)
            val oldOctane = cached?.highOctane
                ?: sharedPrefs.getFloat(AuthorizedFuelPriceService.KEY_HIGH_OCTANE, AuthorizedFuelPriceService.VERIFIED_HIGH_OCTANE_PRICE)

            // Fetch cross-checked national rates from PSO, Shell, APL, PetrolRateToday
            // and HamariWeb (see PakistanFuelPriceSources).
            // On failure this returns the cached prices marked not live.
            val authorizedPrices = AuthorizedFuelPriceService.fetchAuthorizedPrices(cached)
            val isLive = authorizedPrices.isLive
            // Never regress a good cache with fallback values from a failed fetch.
            val newPetrol = if (isLive) authorizedPrices.petrol else oldPetrol
            val newDiesel = if (isLive) authorizedPrices.diesel else oldDiesel
            val newOctane = if (isLive) authorizedPrices.highOctane else oldOctane
            val sourceName = authorizedPrices.source

            com.example.util.DebugLogger.i("FuelPriceWorker",
                "Authorized website prices fetched: petrol=$newPetrol diesel=$newDiesel octane=$newOctane " +
                "(source=$sourceName, live=$isLive)")

            if (isLive) {
                // Persist only live prices so an offline launch keeps the last good rates.
                AuthorizedFuelPriceService.persistPrices(sharedPrefs, authorizedPrices)

                // Push to Firestore so the ViewModel's real-time listener picks up the update
                // and ALL connected devices sync immediately — not just on next app restart.
                try {
                    val firestore = com.google.firebase.firestore.FirebaseFirestore.getInstance()
                    firestore.collection("system_config").document("fuel_rates").set(
                        mapOf(
                            "petrol" to newPetrol.toDouble(),
                            "diesel" to newDiesel.toDouble(),
                            "highOctane" to newOctane.toDouble(),
                            "updatedAt" to System.currentTimeMillis(),
                            "source" to sourceName,
                            "isLive" to true,
                            "effectiveDate" to (authorizedPrices.effectiveDate ?: "")
                        ),
                        com.google.firebase.firestore.SetOptions.merge()
                    )
                    com.example.util.DebugLogger.i("FuelPriceWorker",
                        "Pushed authorized website prices to Firestore: petrol=$newPetrol diesel=$newDiesel octane=$newOctane ($sourceName)")
                } catch (e: Exception) {
                    com.example.util.DebugLogger.w("FuelPriceWorker",
                        "Firestore push failed (prices saved locally): ${e.message}")
                }
            } else {
                com.example.util.DebugLogger.i("FuelPriceWorker",
                    "Offline/parse failure — keeping cached prices: petrol=$newPetrol diesel=$newDiesel octane=$newOctane")
            }

            // Check admin notification permission and schedule interval settings
            val notifPrefs = appContext.getSharedPreferences("zyphuel_notification_settings", Context.MODE_PRIVATE)
            val intervalHours = notifPrefs.getInt("price_notification_interval_hours", 4)
            val priceNotifsAllowed = notifPrefs.getBoolean("price_notifications_allowed", true)

            val notificationManager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val systemNotifsEnabled = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                notificationManager.areNotificationsEnabled()
            } else true

            val todayDateStr = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())

            // Honour the admin-selected broadcast interval instead of notifying on
            // every worker run (prevents notification spam and wasted work).
            val now = System.currentTimeMillis()
            val lastSentAt = notifPrefs.getLong("last_sent_price_notif_time", 0L)
            val intervalMillis = intervalHours.coerceAtLeast(1).toLong() * 60L * 60L * 1000L
            val intervalElapsed = now - lastSentAt >= intervalMillis

            // Detect actual price changes
            val petrolChanged = newPetrol > 0f && abs(newPetrol - oldPetrol) > 0.01f
            val dieselChanged = newDiesel > 0f && abs(newDiesel - oldDiesel) > 0.01f
            val octaneChanged = newOctane > 0f && abs(newOctane - oldOctane) > 0.01f
            val anyPriceChanged = petrolChanged || dieselChanged || octaneChanged

            // Prices are announced when they actually move (increase or decrease),
            // never on a timer alone — that was pure notification spam.
            val allowSending =
                priceNotifsAllowed && systemNotifsEnabled && intervalElapsed && anyPriceChanged

            // FuelPriceWorker persists and compares raw source rates. Notifications
            // derive each customer pump price through the shared helper exactly once.
            val displayPetrol = com.example.util.FeeConstants.getPumpRate(newPetrol, "Petrol")
            val displayDiesel = com.example.util.FeeConstants.getPumpRate(newDiesel, "Diesel")
            val displayOctane = com.example.util.FeeConstants.getPumpRate(newOctane, "High-Octane")

            val title = if (anyPriceChanged) {
                "⛽ Fuel Prices Updated"
            } else {
                "⛽ Pakistan Fuel Prices Today"
            }
            val displaySource = if (isLive) sourceName else "last verified"

            // Format prices with 2 decimal places
            val petrolStr = String.format("%.2f", displayPetrol)
            val dieselStr = String.format("%.2f", displayDiesel)
            val octaneStr = String.format("%.2f", displayOctane)

            // "Petrol ↑ Rs. 317.00 → 315.00" for each product that moved.
            fun delta(label: String, was: Float, updated: Float): String {
                val arrow = if (updated > was) "↑" else "↓"
                return "$label $arrow Rs. ${String.format("%.2f", was)} → ${String.format("%.2f", updated)}"
            }
            val changeSummary = buildList {
                if (petrolChanged) add(delta("Petrol", oldPetrol, newPetrol))
                if (dieselChanged) add(delta("Diesel", oldDiesel, newDiesel))
                if (octaneChanged) add(delta("Hi-Octane", oldOctane, newOctane))
            }.joinToString("  •  ")

            val message = if (anyPriceChanged) {
                "$changeSummary  |  Now: Petrol Rs. $petrolStr/L • Diesel Rs. $dieselStr/L • Hi-Octane Rs. $octaneStr/L  ($displaySource)"
            } else {
                "Petrol: Rs. $petrolStr/L  •  Diesel: Rs. $dieselStr/L  •  Hi-Octane: Rs. $octaneStr/L  ($displaySource)"
            }

            if (allowSending) {
                notifPrefs.edit()
                    .putString("last_sent_price_notif_date", todayDateStr)
                    .putLong("last_sent_price_notif_time", now)
                    .apply()

                val db = AppDatabase.getDatabase(appContext)
                db.notificationDao().insertNotification(
                    NotificationEntity(
                        title = title,
                        message = message,
                        targetRole = "all",
                        timestamp = System.currentTimeMillis()
                    )
                )

                sendSystemNotification(title, message)
            } else {
                com.example.util.DebugLogger.i("FuelPriceWorker", "Price update notification suppressed. Allowed: $priceNotifsAllowed, OS Enabled: $systemNotifsEnabled, Interval: ${intervalHours}h")
            }

            Result.success()
        } catch (e: Exception) {
            e.printStackTrace()
            com.example.util.DebugLogger.e("FuelPriceWorker", "Worker failed: ${e.message}")
            Result.retry()
        }
    }

    private fun sendSystemNotification(title: String, message: String) {
        com.example.util.ZyphuelNotificationHelper.dispatchModernNotification(
            context = appContext,
            title = title,
            message = message,
            senderName = "Zyphuel Fuel Alert",
            openScreen = "customer_home",
            includeFuelActions = true
        )
    }

    companion object {
        private const val WORK_NAME = "ZyphuelFuelPriceUpdateWork"
        private const val IMMEDIATE_WORK_NAME = "ZyphuelFuelPriceImmediateWork"
        private const val IMMEDIATE_THROTTLE_MS = 60_000L

        /**
         * Schedule periodic authorized-website fuel price synchronization.
         * Runs every [intervalHours] hours to check for published price updates.
         * The website publishes updates as they are announced; checking every few
         * hours keeps devices current without hammering the endpoint.
         */
        fun schedulePeriodicPriceWork(context: Context, intervalHours: Int = 4, isEnabled: Boolean = true) {
            val workManager = WorkManager.getInstance(context)
            if (!isEnabled) {
                workManager.cancelUniqueWork(WORK_NAME)
                return
            }

            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val periodicRequest = PeriodicWorkRequestBuilder<FuelPriceWorker>(
                intervalHours.toLong(), TimeUnit.HOURS
            )
                .setConstraints(constraints)
                .setInitialDelay(1, TimeUnit.MINUTES) // Small delay on first run
                .setBackoffCriteria(
                    BackoffPolicy.EXPONENTIAL,
                    WorkRequest.MIN_BACKOFF_MILLIS,
                    TimeUnit.MILLISECONDS
                )
                .build()

            workManager.enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                periodicRequest
            )

            com.example.util.DebugLogger.i("FuelPriceWorker",
                "Periodic authorized-website price sync scheduled every ${intervalHours}h")

            // Also trigger an immediate one-time sync
            triggerImmediatePriceWork(context)
        }

        fun triggerImmediatePriceWork(context: Context, force: Boolean = false) {
            try {
                val prefs = context.getSharedPreferences(
                    AuthorizedFuelPriceService.PREFS_NAME, Context.MODE_PRIVATE
                )
                val lastAttempt = prefs.getLong(AuthorizedFuelPriceService.KEY_LAST_ATTEMPT, 0L)
                if (!force && System.currentTimeMillis() - lastAttempt < IMMEDIATE_THROTTLE_MS) {
                    com.example.util.DebugLogger.i("FuelPriceWorker",
                        "Immediate sync throttled (last attempt < 60s ago)")
                    return
                }

                val oneTimeRequest = OneTimeWorkRequestBuilder<FuelPriceWorker>()
                    .setConstraints(
                        Constraints.Builder()
                            .setRequiredNetworkType(NetworkType.CONNECTED)
                            .build()
                    )
                    .build()

                // Unique + REPLACE: startup, reconnect and manual refresh dedupe into one run.
                WorkManager.getInstance(context).enqueueUniqueWork(
                    IMMEDIATE_WORK_NAME,
                    ExistingWorkPolicy.REPLACE,
                    oneTimeRequest
                )
                com.example.util.DebugLogger.i("FuelPriceWorker", "Immediate authorized website price sync triggered")
            } catch (e: Exception) {
                // Never let a background/connectivity trigger crash the app.
                com.example.util.DebugLogger.e("FuelPriceWorker",
                    "Immediate sync scheduling failed: ${e.message}", e)
            } catch (t: Throwable) {
                com.example.util.DebugLogger.e("FuelPriceWorker",
                    "Immediate sync scheduling error: ${t.message}", t)
            }
        }
    }
}
