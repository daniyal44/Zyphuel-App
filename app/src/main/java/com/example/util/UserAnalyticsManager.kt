package com.example.util

import android.content.Context
import android.os.Build
import com.example.data.AppRepository
import com.example.data.UserSessionEntity
import com.example.data.UserEventEntity
import com.example.data.UserSatisfactionEntity
import com.example.ui.MainViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.Locale

/**
 * UserAnalyticsManager - Centralized user analytics tracking for Zyphuel app.
 * Tracks:
 * - Session duration (how long users stay on the app)
 * - Button clicks (which buttons users interact with)
 * - Service usage (which fuel services are used more)
 * - App open/close times
 * - User satisfaction scores
 */
class UserAnalyticsManager(
    private val repository: AppRepository,
    private val scope: CoroutineScope
) {
    private var currentSessionId: Int = 0
    private var sessionStartTime: Long = 0L

    /**
     * Called when app moves to foreground / user opens app
     */
    fun trackAppOpen(userEmail: String, userName: String, role: String, appVersion: String) {
        val now = System.currentTimeMillis()
        sessionStartTime = now

        scope.launch(Dispatchers.IO) {
            try {
                // End any existing active session first
                val activeSession = repository.userSessionDao.getActiveSession(userEmail)
                if (activeSession != null) {
                    repository.userSessionDao.endSession(
                        activeSession.id,
                        now,
                        activeSession.totalDurationSeconds,
                        now
                    )
                }

                // Create new session
                val session = UserSessionEntity(
                    userEmail = userEmail,
                    userName = userName,
                    role = role,
                    sessionStart = now,
                    sessionEnd = null,
                    totalDurationSeconds = 0,
                    timesAppOpened = (activeSession?.timesAppOpened ?: 0) + 1,
                    totalTimeInForegroundSeconds = 0,
                    totalTimeInBackgroundSeconds = 0,
                    lastActivityAt = now,
                    currentScreen = "home",
                    appVersion = appVersion,
                    country = "Pakistan",
                    city = ""
                )

                val insertedId = repository.userSessionDao.insertSession(session)
                currentSessionId = insertedId.toInt()
                DebugLogger.i("UserAnalyticsManager", "New user session tracked: id=$insertedId, email=$userEmail")
            } catch (e: Exception) {
                DebugLogger.w("UserAnalyticsManager", "Failed to track app open: ${e.message}")
            }
        }
    }

    /**
     * Called when app goes to background / user closes app
     */
    fun trackAppClose(userEmail: String, userName: String, appVersion: String) {
        val now = System.currentTimeMillis()

        scope.launch(Dispatchers.IO) {
            try {
                val activeSession = repository.userSessionDao.getActiveSession(userEmail)
                if (activeSession != null) {
                    val durationMs = now - activeSession.sessionStart
                    val durationSeconds = (durationMs / 1000).toInt()

                    repository.userSessionDao.endSession(
                        activeSession.id,
                        now,
                        activeSession.totalDurationSeconds + durationSeconds,
                        now
                    )

                    // Also create a UserEvent for APP_CLOSE
                    val event = UserEventEntity(
                        userEmail = userEmail,
                        userName = userName,
                        sessionId = activeSession.id,
                        eventType = "APP_CLOSE",
                        eventName = "app_close",
                        eventDetails = "",
                        screenName = "home",
                        durationMs = durationMs,
                        appVersion = appVersion
                    )
                    repository.userEventDao.insertEvent(event)

                    DebugLogger.i("UserAnalyticsManager", "User session closed: duration=${durationSeconds}s, email=$userEmail")
                }
            } catch (e: Exception) {
                DebugLogger.w("UserAnalyticsManager", "Failed to track app close: ${e.message}")
            }
        }
    }

    /**
     * Called when a button is clicked in the UI
     */
    fun trackButtonClick(userEmail: String, userName: String, eventName: String, screenName: String = "", details: Map<String, Any?> = emptyMap(), appVersion: String) {
        val now = System.currentTimeMillis()

        scope.launch(Dispatchers.IO) {
            try {
                val activeSession = repository.userSessionDao.getActiveSession(userEmail)
                val sessionId = activeSession?.id ?: 0

                val eventType = when (eventName) {
                    in listOf("order_now", "confirm_order", "save_pin", "login_btn", "logout_btn") -> "BUTTON_CLICK"
                    in listOf("fuel_price_screen", "tracker_screen", "admin_dashboard", "customer_home", "rider_home") -> "SCREEN_VIEW"
                    in listOf("place_order", "place_delivery_order", "place_cod_order") -> "ORDER_PLACED"
                    else -> "BUTTON_CLICK"
                }

                val eventDetails = JSONObject().apply {
                    put("event_name", eventName)
                    put("screen_name", screenName)
                    details.forEach { (k, v) -> put(k, v) }
                }.toString()

                val event = UserEventEntity(
                    userEmail = userEmail,
                    userName = userName,
                    sessionId = sessionId,
                    eventType = eventType,
                    eventName = eventName,
                    eventDetails = eventDetails,
                    screenName = screenName,
                    timestamp = now,
                    durationMs = 0,
                    appVersion = appVersion
                )

                repository.userEventDao.insertEvent(event)
                DebugLogger.i("UserAnalyticsManager", "Button click tracked: $eventName on screen=$screenName")
            } catch (e: Exception) {
                DebugLogger.w("UserAnalyticsManager", "Failed to track button click: ${e.message}")
            }
        }
    }

    /**
     * Called when a fuel service is used (selected Petrol/Diesel/HOBC)
     */
    fun trackServiceUsed(userEmail: String, userName: String, serviceType: String, quantity: Int?, price: Double?, appVersion: String) {
        val now = System.currentTimeMillis()

        scope.launch(Dispatchers.IO) {
            try {
                val activeSession = repository.userSessionDao.getActiveSession(userEmail)
                val sessionId = activeSession?.id ?: 0

                val eventName = when (serviceType.lowercase(Locale.US)) {
                    "petrol" -> "petrol_service"
                    "diesel" -> "diesel_service"
                    "high-octane", "hoeb", "hoctane" -> "high_octane_service"
                    else -> "service_used"
                }

                val eventDetails = JSONObject().apply {
                    put("service_type", serviceType)
                    put("quantity_liters", quantity)
                    put("price_rs", price)
                }.toString()

                val event = UserEventEntity(
                    userEmail = userEmail,
                    userName = userName,
                    sessionId = sessionId,
                    eventType = "SERVICE_USED",
                    eventName = eventName,
                    eventDetails = eventDetails,
                    screenName = "order",
                    timestamp = now,
                    appVersion = appVersion
                )

                repository.userEventDao.insertEvent(event)
                DebugLogger.i("UserAnalyticsManager", "Service used tracked: $eventName for email=$userEmail")
            } catch (e: Exception) {
                DebugLogger.w("UserAnalyticsManager", "Failed to track service used: ${e.message}")
            }
        }
    }

    /**
     * Called to record user satisfaction score after delivery/rating
     */
    fun trackUserSatisfaction(userEmail: String, userName: String, score: Int, feedback: String?, category: String, appVersion: String) {
        val now = System.currentTimeMillis()

        scope.launch(Dispatchers.IO) {
            try {
                val satisfaction = UserSatisfactionEntity(
                    userEmail = userEmail,
                    userName = userName,
                    satisfactionScore = score, // 1-5 scale
                    feedbackText = feedback ?: "",
                    feedbackCategory = category,
                    appVersion = appVersion,
                    timestamp = now
                )

                repository.userSatisfactionDao.insertSatisfaction(satisfaction)

                // Also update the current session's userSatisfied flag
                val activeSession = repository.userSessionDao.getActiveSession(userEmail)
                if (activeSession != null) {
                    repository.userSessionDao.updateSatisfaction(activeSession.id, score >= 3)
                }

                DebugLogger.i("UserAnalyticsManager", "User satisfaction tracked: score=$score, category=$category, email=$userEmail")
            } catch (e: Exception) {
                DebugLogger.w("UserAnalyticsManager", "Failed to track user satisfaction: ${e.message}")
            }
        }
    }
}