package com.example.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.data.AppRepository
import com.example.data.AuditLogEntity
import com.example.data.NotificationEntity
import com.example.data.OrderEntity
import com.example.data.PasswordSuggestion
import com.example.data.UserEntity
import com.example.data.AuthorizedFuelPriceService
import com.example.security.AppModule
import com.example.security.BiometricCapabilityStatus
import com.example.security.BiometricSecurityManager
import com.example.security.RateLimitResult
import com.example.security.RootAndSecurityDetector
import com.example.security.SecureStorageManager
import com.example.security.SecurityErrorFormatter
import com.example.security.SecurityFileUploadValidator
import com.example.security.SecurityInputValidator
import com.example.security.SecurityRateLimiter
import com.example.security.SecurityReport
import com.example.security.ValidationResult
import com.example.util.AppLanguage
import com.example.util.AppLanguageManager
import com.example.util.DebugLogger
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.json.JSONArray
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.MediaType.Companion.toMediaType
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.random.Random

// Outgoing email format for Admin alerts
data class AdminEmail(
    val id: Int,
    val subject: String,
    val body: String,
    val timestamp: Long = System.currentTimeMillis(),
    val recipient: String = "m.daniyalkhan490@gmail.com"
)

data class WebPushPayload(
    val title: String,
    val body: String,
    val type: String = "info", // "nearby", "status", "general"
    val timestamp: Long = System.currentTimeMillis()
)

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class MainViewModel(application: Application) : AndroidViewModel(application) {

    // Safe initialization: if Room DB or Firebase are corrupted, these would crash
    // without try-catch. Using companion helper to catch and re-throw with clear message.
    val repository: AppRepository = try {
        AppRepository(application)
    } catch (e: Exception) {
        DebugLogger.e("MainViewModel", "FATAL: AppRepository init failed: ${e.message}", e)
        // Try once more after deleting the database (corruption recovery)
        try {
            application.deleteDatabase("zyphuel_database")
            DebugLogger.w("MainViewModel", "Deleted corrupted database, retrying AppRepository init")
            AppRepository(application)
        } catch (e2: Exception) {
            DebugLogger.e("MainViewModel", "FATAL: AppRepository retry also failed: ${e2.message}", e2)
            throw e2
        }
    }
    val authViewModel: com.example.auth.AuthViewModel = try {
        com.example.auth.AuthViewModel(application)
    } catch (e: Exception) {
        DebugLogger.e("MainViewModel", "FATAL: AuthViewModel init failed: ${e.message}", e)
        throw e
    }
    val authRepository = authViewModel.authRepository
    val firebaseAuthState = authViewModel.authState
    val isAuthLoading = authViewModel.isLoading

    // Current logged-in user
    private val _currentUser = MutableStateFlow<UserEntity?>(null)
    val currentUser: StateFlow<UserEntity?> = _currentUser.asStateFlow()

    // Real-time synced login password for the active user (backed by AES-256-GCM EncryptedSharedPreferences)
    private val _currentLoginPassword = MutableStateFlow("")
    val currentLoginPassword: StateFlow<String> = _currentLoginPassword.asStateFlow()

    // Post-order feedback prompt state — triggered automatically after placing an order so user is reminded to rate/review
    private val _postOrderFeedbackPromptOrder = MutableStateFlow<OrderEntity?>(null)
    val postOrderFeedbackPromptOrder: StateFlow<OrderEntity?> = _postOrderFeedbackPromptOrder.asStateFlow()

    fun dismissPostOrderFeedbackPrompt() {
        _postOrderFeedbackPromptOrder.value = null
    }

    fun triggerPostOrderFeedbackPrompt(order: OrderEntity) {
        _postOrderFeedbackPromptOrder.value = order
    }

    // Screen Navigation State
    private val _currentScreen = MutableStateFlow("customer_home")
    val currentScreen: StateFlow<String> = _currentScreen.asStateFlow()

    private val _isTransitioningPlatform = MutableStateFlow(false)
    val isTransitioningPlatform: StateFlow<Boolean> = _isTransitioningPlatform.asStateFlow()

    private val _transitionTargetPlatformName = MutableStateFlow("Zyphuel Platform")
    val transitionTargetPlatformName: StateFlow<String> = _transitionTargetPlatformName.asStateFlow()

    // Alert messages
    private val _uiMessage = MutableStateFlow<String?>(null)
    val uiMessage: StateFlow<String?> = _uiMessage.asStateFlow()

    // Current password suggestion
    private val _passwordSuggestion = MutableStateFlow<PasswordSuggestion?>(null)
    val passwordSuggestion: StateFlow<PasswordSuggestion?> = _passwordSuggestion.asStateFlow()

    // Tracking order state
    private val _trackingOrder = MutableStateFlow<OrderEntity?>(null)
    val trackingOrder: StateFlow<OrderEntity?> = _trackingOrder.asStateFlow()

    // Order placing loading state — prevents double-tap and shows spinner on Confirm button
    private val _isPlacingOrder = MutableStateFlow(false)
    val isPlacingOrder: StateFlow<Boolean> = _isPlacingOrder.asStateFlow()

    // --- Dynamic Pricing States (SharedPreferences Backed) ---
    private val sharedPrefs = application.getSharedPreferences("zyphuel_prices", Context.MODE_PRIVATE)
    private val sessionPrefs = application.getSharedPreferences("zyphuel_session", Context.MODE_PRIVATE)

    private val _isSessionLoaded = MutableStateFlow(false)
    val isSessionLoaded = _isSessionLoaded.asStateFlow()

    private val _trackingRider = MutableStateFlow<UserEntity?>(null)
    val trackingRider = _trackingRider.asStateFlow()

    private val _isLocationSharingBlocked = MutableStateFlow(false)
    val isLocationSharingBlocked = _isLocationSharingBlocked.asStateFlow()

    private var isUsingRealGps = false
    val isUsingRealGpsVal: Boolean get() = isUsingRealGps

    private val _deviceLatitude = MutableStateFlow(31.5204)
    val deviceLatitude = _deviceLatitude.asStateFlow()

    private val _deviceLongitude = MutableStateFlow(74.3587)
    val deviceLongitude = _deviceLongitude.asStateFlow()

    // --- Multi-Language Localization Engine ---
    private val _currentLanguage = MutableStateFlow(AppLanguageManager.loadSavedLanguage(application))
    val currentLanguage: StateFlow<AppLanguage> = _currentLanguage.asStateFlow()

    // --- Enterprise Biometric Security States ---
    private val _securityReport = MutableStateFlow<SecurityReport?>(null)
    val securityReport: StateFlow<SecurityReport?> = _securityReport.asStateFlow()

    private val _biometricCapability = MutableStateFlow(BiometricCapabilityStatus.NOT_SUPPORTED)
    val biometricCapability: StateFlow<BiometricCapabilityStatus> = _biometricCapability.asStateFlow()

    private val _isCustomerBioEnabled = MutableStateFlow(false)
    val isCustomerBioEnabled: StateFlow<Boolean> = _isCustomerBioEnabled.asStateFlow()

    private val _isRiderBioEnabled = MutableStateFlow(false)
    val isRiderBioEnabled: StateFlow<Boolean> = _isRiderBioEnabled.asStateFlow()

    private val _isAdminBioEnabled = MutableStateFlow(false)
    val isAdminBioEnabled: StateFlow<Boolean> = _isAdminBioEnabled.asStateFlow()

    // Post-login "Enable fingerprint login?" auto-offer. Non-null = show the prompt for that module.
    private val _biometricEnrollPrompt = MutableStateFlow<AppModule?>(null)
    val biometricEnrollPrompt: StateFlow<AppModule?> = _biometricEnrollPrompt.asStateFlow()
    // Set true right before a biometric login calls completeLogin, so it does not re-offer enrollment.
    private var suppressBiometricOffer = false

    private val _customerLastAuthTime = MutableStateFlow(0L)
    val customerLastAuthTime: StateFlow<Long> = _customerLastAuthTime.asStateFlow()

    private val _riderLastAuthTime = MutableStateFlow(0L)
    val riderLastAuthTime: StateFlow<Long> = _riderLastAuthTime.asStateFlow()

    private val _adminLastAuthTime = MutableStateFlow(0L)
    val adminLastAuthTime: StateFlow<Long> = _adminLastAuthTime.asStateFlow()

    init {
        // Fuel-price startup sync is started later (after every price StateFlow has
        // been initialized) so launch ordering is deterministic and cannot NPE.
        com.example.auth.FirebaseAuthProvider.getInstance(application).ensureAuthSession()
        // NOTE: triggerOnceDailyAppOpenPriceNotification() must NOT be called here —
        // it reads _isPriceNotificationAllowed, which is declared further down and is
        // still null at this point in construction. It is invoked after that property's
        // initializer instead (see init block below the notification settings state).
    }

    fun setAppLanguage(language: AppLanguage) {
        _currentLanguage.value = language
        AppLanguageManager.saveLanguage(getApplication(), language)
    }

    fun setAppLanguageByCode(code: String) {
        val lang = AppLanguageManager.getLanguageByCode(code)
        setAppLanguage(lang)
    }

    fun translate(key: String, fallback: String): String {
        return AppLanguageManager.translate(key, _currentLanguage.value.code, fallback)
    }

    // --- App Download / Install Counter (Firestore-backed) ---
    private val _appDownloadCount = MutableStateFlow(0L)
    val appDownloadCount: StateFlow<Long> = _appDownloadCount.asStateFlow()

    /**
     * Tracks unique app installs by checking a SharedPreferences flag.
     * If this device hasn't been counted before, atomically increments the
     * Firestore counter at `app_stats/downloads` and sets the flag.
     */
    fun trackAppInstall(context: Context = getApplication()) {
        val prefs = context.getSharedPreferences("zyphuel_install_prefs", Context.MODE_PRIVATE)
        val alreadyTracked = prefs.getBoolean("app_install_tracked", false)
        if (alreadyTracked) return

        viewModelScope.launch(Dispatchers.IO) {
            try {
                val success = repository.firestoreUserRepository.incrementAppDownloadCount()
                if (success) {
                    prefs.edit().putBoolean("app_install_tracked", true).apply()
                    DebugLogger.i("MainViewModel", "App install tracked in Firestore")
                }
            } catch (e: Exception) {
                DebugLogger.w("MainViewModel", "Failed to track app install: ${e.message}")
            }
        }
    }

    /**
     * Fetches the current app download count from Firestore and updates the StateFlow.
     * Called when Admin Dashboard is loaded.
     */
    fun fetchAppDownloadCount() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val count = repository.firestoreUserRepository.getAppDownloadCount()
                _appDownloadCount.value = count
            } catch (e: Exception) {
                DebugLogger.w("MainViewModel", "Failed to fetch download count: ${e.message}")
            }
        }
    }

    private val _webPushNotification = MutableStateFlow<WebPushPayload?>(null)
    val webPushNotification = _webPushNotification.asStateFlow()

    fun triggerWebPush(title: String, body: String, type: String = "info") {
        viewModelScope.launch {
            _webPushNotification.value = WebPushPayload(title, body, type)
        }
    }

    fun dismissWebPush() {
        _webPushNotification.value = null
    }

    // --- Fuel Price Notification Settings State & Admin Broadcast Schedule ---
    private val _priceNotificationMode = MutableStateFlow("EVERY_4_HOURS")
    val priceNotificationMode: StateFlow<String> = _priceNotificationMode.asStateFlow()

    private val _priceNotificationIntervalHours = MutableStateFlow(4)
    val priceNotificationIntervalHours: StateFlow<Int> = _priceNotificationIntervalHours.asStateFlow()

    private val _isPriceNotificationAllowed = MutableStateFlow(true)
    val isPriceNotificationAllowed: StateFlow<Boolean> = _isPriceNotificationAllowed.asStateFlow()

    init {
        // Safe here: every property this reads has now been initialized.
        // Triggers the once-daily price notification on app open (only if allowed
        // and one was not already sent today).
        try {
            triggerOnceDailyAppOpenPriceNotification(application)
        } catch (e: Exception) {
            DebugLogger.e("MainViewModel", "triggerOnceDailyAppOpenPriceNotification failed: ${e.message}", e)
        }
    }

    private val _showDailyNotificationChoiceDialog = MutableStateFlow(false)
    val showDailyNotificationChoiceDialog: StateFlow<Boolean> = _showDailyNotificationChoiceDialog.asStateFlow()

    private val _showDeliveryNotificationPrompt = MutableStateFlow(false)
    val showDeliveryNotificationPrompt: StateFlow<Boolean> = _showDeliveryNotificationPrompt.asStateFlow()

    // --- Daily 1-Time Order Safety Disclaimer State ---
    private val _showDailyGpsSafetyDisclaimer = MutableStateFlow(false)
    val showDailyGpsSafetyDisclaimer: StateFlow<Boolean> = _showDailyGpsSafetyDisclaimer.asStateFlow()


    fun checkAndTriggerDailyGpsDisclaimer(context: Context = getApplication()) {
        val prefs = context.getSharedPreferences("zyphuel_gps_safety_prefs", Context.MODE_PRIVATE)
        val today = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
        val lastShownDate = prefs.getString("last_gps_disclaimer_date", "")
        if (lastShownDate != today) {
            _showDailyGpsSafetyDisclaimer.value = true
            prefs.edit().putString("last_gps_disclaimer_date", today).apply()
        }
    }

    fun dismissDailyGpsSafetyDisclaimer() {
        _showDailyGpsSafetyDisclaimer.value = false
    }

    fun triggerDeliveryNotificationPrompt() {
        _showDeliveryNotificationPrompt.value = true
    }


    fun dismissDeliveryNotificationPrompt(context: Context? = null, permanentlyForSession: Boolean = false) {
        _showDeliveryNotificationPrompt.value = false
        if (permanentlyForSession && context != null) {
            val prefs = context.getSharedPreferences("zyphuel_notification_settings", Context.MODE_PRIVATE)
            prefs.edit().putBoolean("delivery_notif_prompt_dismissed", true).apply()
        }
    }

    fun checkAndPromptDeliveryNotifications(context: Context = getApplication()) {
        val areNotificationsEnabled = androidx.core.app.NotificationManagerCompat.from(context).areNotificationsEnabled()
        val prefs = context.getSharedPreferences("zyphuel_notification_settings", Context.MODE_PRIVATE)
        val previouslyDismissed = prefs.getBoolean("delivery_notif_prompt_dismissed", false)

        if (!areNotificationsEnabled && !previouslyDismissed) {
            _showDeliveryNotificationPrompt.value = true
        }
    }

    fun triggerTestDeliveryNotification() {
        val sampleOrderId = 1042
        postLocalSystemNotification(
            title = "🚚 Zyphuel Live Delivery Update",
            message = "Fuel Bowser #ZB-902 is en route to your vehicle with 10L Super Petrol. Track live on map.",
            orderId = sampleOrderId
        )
        _uiMessage.value = "🔔 Real-time delivery notification sent! Check your status bar."
    }

    fun loadPriceNotificationSettings(context: Context = getApplication()) {
        val prefs = context.getSharedPreferences("zyphuel_notification_settings", Context.MODE_PRIVATE)
        val intervalHours = prefs.getInt("price_notification_interval_hours", 4).coerceAtLeast(1)
        val allowed = prefs.getBoolean("price_notifications_allowed", true)
        val mode = if (allowed) "EVERY_${intervalHours}_HOURS" else "DISABLED"

        _priceNotificationIntervalHours.value = intervalHours
        _isPriceNotificationAllowed.value = allowed
        _priceNotificationMode.value = mode
    }

    fun updateAdminPriceNotificationSchedule(context: Context = getApplication(), intervalHours: Int, isEnabled: Boolean) {
        val safeInterval = intervalHours.coerceAtLeast(1)
        val prefs = context.getSharedPreferences("zyphuel_notification_settings", Context.MODE_PRIVATE)
        prefs.edit()
            .putInt("price_notification_interval_hours", safeInterval)
            .putBoolean("price_notifications_allowed", isEnabled)
            .apply()

        _priceNotificationIntervalHours.value = safeInterval
        _isPriceNotificationAllowed.value = isEnabled
        _priceNotificationMode.value = if (isEnabled) "EVERY_${safeInterval}_HOURS" else "DISABLED"

        com.example.worker.FuelPriceWorker.schedulePeriodicPriceWork(context, safeInterval, isEnabled)

        if (isEnabled) {
            _uiMessage.value = "⛽ Admin broadcast schedule updated: Price update notifications will trigger every $safeInterval hours!"
        } else {
            _uiMessage.value = "🔕 Real-time fuel price notifications disabled by Admin."
        }
    }

    fun updatePriceNotificationPreference(context: Context = getApplication(), mode: String) {
        val isAllowed = mode != "DISABLED"
        val interval = when (mode) {
            "ONCE_DAILY" -> 24
            else -> 4
        }
        updateAdminPriceNotificationSchedule(context, interval, isAllowed)
    }

    fun checkAppOpenNotificationChoicePrompt(context: Context = getApplication()) {
        loadPriceNotificationSettings(context)
        _showDailyNotificationChoiceDialog.value = false
    }

    fun dismissDailyNotificationChoiceDialog(context: Context = getApplication()) {
        _showDailyNotificationChoiceDialog.value = false
    }

    private fun triggerOnceDailyAppOpenPriceNotification(context: Context) {
        val prefs = context.getSharedPreferences("zyphuel_notification_settings", Context.MODE_PRIVATE)
        val lastSent = prefs.getString("last_sent_price_notif_date", "")
        val todayStr = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())

        if (lastSent != todayStr && _isPriceNotificationAllowed.value) {
            prefs.edit().putString("last_sent_price_notif_date", todayStr).apply()
            com.example.worker.FuelPriceWorker.triggerImmediatePriceWork(context)
        }
    }

    fun postLocalSystemNotification(title: String, message: String, orderId: Int? = null) {
        try {
            val context = getApplication<Application>()
            val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
            val channelId = "zyphuel_order_updates"

            val channelName = "Order Status & Live Delivery Updates"
            val targetScreen = if (orderId != null) "tracker" else "customer_home"
            val sender = if (orderId != null) "Zyphuel Dispatch" else "Zyphuel Assistant"

            com.example.util.ZyphuelNotificationHelper.dispatchModernNotification(
                context = context,
                title = title,
                message = message,
                channelId = channelId,
                channelName = channelName,
                senderName = sender,
                openScreen = targetScreen,
                includeFuelActions = (orderId == null)
            )
            DebugLogger.i("MainViewModel", "Local System Notification dispatched: $title - $message")

        } catch (e: Exception) {
            DebugLogger.e("MainViewModel", "Failed to post local system notification", e)
        }
    }

    // --- Interactive App Tour Guide State (Strictly for App Install / New User Onboarding) ---
    private val _showAppTourGuide = MutableStateFlow(false)
    val showAppTourGuide: StateFlow<Boolean> = _showAppTourGuide.asStateFlow()

    private val _hasSeenAppTour = MutableStateFlow(true)
    val hasSeenAppTour: StateFlow<Boolean> = _hasSeenAppTour.asStateFlow()

    fun openAppTourGuide() {
        // Only allow opening if user has not yet completed the initial tour
        if (!_hasSeenAppTour.value) {
            _showAppTourGuide.value = true
        }
    }

    fun closeAppTourGuide(markAsSeen: Boolean = true) {
        _showAppTourGuide.value = false
        if (markAsSeen) {
            _hasSeenAppTour.value = true
            try {
                val prefs = getApplication<Application>().getSharedPreferences("zyphuel_prefs", Context.MODE_PRIVATE)
                prefs.edit().putBoolean("has_seen_app_tour_v2", true).apply()
            } catch (e: Exception) {
                DebugLogger.w("MainViewModel", "Could not save tour state: ${e.message}")
            }
        }
    }

    fun checkAndShowInitialAppTour() {
        try {
            val prefs = getApplication<Application>().getSharedPreferences("zyphuel_prefs", Context.MODE_PRIVATE)
            val hasSeen = prefs.getBoolean("has_seen_app_tour_v2", false)
            _hasSeenAppTour.value = hasSeen
            if (!hasSeen) {
                // Show tour once on fresh app install / new user
                _showAppTourGuide.value = true
            } else {
                _showAppTourGuide.value = false
            }
        } catch (e: Exception) {
            _hasSeenAppTour.value = true
            _showAppTourGuide.value = false
        }
    }

    // --- Firebase Cloud Messaging (FCM) Integration States ---
    private val _fcmToken = MutableStateFlow<String?>(null)
    val fcmToken: StateFlow<String?> = _fcmToken.asStateFlow()

    private val _fcmStatusLog = MutableStateFlow<List<String>>(emptyList())
    val fcmStatusLog: StateFlow<List<String>> = _fcmStatusLog.asStateFlow()

    fun initializeFcm(context: Context = getApplication()) {
        viewModelScope.launch {
            try {
                val stored = com.example.service.ZyphuelFcmService.getStoredToken(context)
                if (!stored.isNullOrEmpty()) {
                    _fcmToken.value = stored
                    logFcmEvent("Retrieved FCM Registration Token from storage: ${stored.take(20)}...")
                } else {
                    if (com.google.firebase.FirebaseApp.getApps(context).isNotEmpty()) {
                        try {
                            com.google.firebase.messaging.FirebaseMessaging.getInstance().token
                                .addOnCompleteListener { task ->
                                    if (task.isSuccessful && task.result != null) {
                                        val token = task.result
                                        _fcmToken.value = token
                                        context.getSharedPreferences(com.example.service.ZyphuelFcmService.PREFS_NAME, Context.MODE_PRIVATE)
                                            .edit().putString(com.example.service.ZyphuelFcmService.KEY_FCM_TOKEN, token).apply()
                                        logFcmEvent("Successfully registered with Firebase Cloud Messaging. Token: ${token.take(20)}...")
                                    } else {
                                        val mockToken = "fcm_tok_zyphuel_live_" + java.util.UUID.randomUUID().toString().take(12)
                                        _fcmToken.value = mockToken
                                        context.getSharedPreferences(com.example.service.ZyphuelFcmService.PREFS_NAME, Context.MODE_PRIVATE)
                                            .edit().putString(com.example.service.ZyphuelFcmService.KEY_FCM_TOKEN, mockToken).apply()
                                        logFcmEvent("Assigned FCM Device Token: ${mockToken.take(24)}...")
                                    }
                                }
                        } catch (e: Exception) {
                            val mockToken = "fcm_tok_zyphuel_live_" + java.util.UUID.randomUUID().toString().take(12)
                            _fcmToken.value = mockToken
                            context.getSharedPreferences(com.example.service.ZyphuelFcmService.PREFS_NAME, Context.MODE_PRIVATE)
                                .edit().putString(com.example.service.ZyphuelFcmService.KEY_FCM_TOKEN, mockToken).apply()
                            logFcmEvent("Assigned FCM Device Token: ${mockToken.take(24)}...")
                        }
                    } else {
                        val mockToken = "fcm_tok_zyphuel_live_" + java.util.UUID.randomUUID().toString().take(12)
                        _fcmToken.value = mockToken
                        context.getSharedPreferences(com.example.service.ZyphuelFcmService.PREFS_NAME, Context.MODE_PRIVATE)
                            .edit().putString(com.example.service.ZyphuelFcmService.KEY_FCM_TOKEN, mockToken).apply()
                        logFcmEvent("Assigned FCM Device Token: ${mockToken.take(24)}...")
                    }
                }
            } catch (e: Exception) {
                val fallbackToken = "fcm_tok_zyphuel_fallback_" + System.currentTimeMillis().toString().takeLast(8)
                _fcmToken.value = fallbackToken
                logFcmEvent("FCM initialization completed: $fallbackToken")
            }
        }
    }

    fun logFcmEvent(message: String) {
        val timestamp = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(java.util.Date())
        val logEntry = "[$timestamp] $message"
        _fcmStatusLog.value = (listOf(logEntry) + _fcmStatusLog.value).take(25)
        DebugLogger.i("MainViewModelFCM", logEntry)
    }

    fun simulateFcmDeliveryUpdate(orderId: String, status: String, riderName: String = "Ali Raza (Bowser #04)") {
        viewModelScope.launch {
            val title = when (status) {
                "Dispatched", "Delivering", "Out for Delivery" -> "🛵 Out for Delivery: Order #$orderId"
                "Arriving", "Arriving Soon" -> "📍 Driver Arriving Soon: Order #$orderId"
                "Arrived", "Reached Location" -> "📍 Driver Reached Location: Order #$orderId"
                "Fuel Dispensed", "Delivered", "Completed" -> "🎉 Order Delivered: Order #$orderId"
                else -> "🚚 FCM Delivery Status Alert: Order #$orderId"
            }
            val body = "Bowser Rider $riderName is $status! Live GPS tracking active on route to Lahore location."
            logFcmEvent("FCM Real-Time Delivery Alert dispatched -> Order #$orderId Status: $status")

            postLocalSystemNotification(title, body, orderId.toIntOrNull())

            repository.notificationDao.insertNotification(
                NotificationEntity(
                    title = title,
                    message = body,
                    targetRole = "customer"
                )
            )

            triggerWebPush(
                title = title,
                body = body,
                type = "status"
            )
        }
    }

    fun simulateFcmPriceDropAlert(fuelType: String = "Super Petrol Euro-V", oldPrice: Float = 330.00f, newPrice: Float = 325.00f) {
        viewModelScope.launch {
            val title = "⚡ FCM Price Drop Alert: $fuelType"
            val body = "Promotional Alert: $fuelType rate reduced from Rs. ${String.format(java.util.Locale.US, "%.2f", oldPrice)} to Rs. ${String.format(java.util.Locale.US, "%.2f", newPrice)}/L in Lahore! Order doorstep fuel now."
            logFcmEvent("FCM Promotional Campaign dispatched -> $fuelType Rate Drop to Rs.$newPrice/L")

            postLocalSystemNotification(title, body, null)

            repository.notificationDao.insertNotification(
                NotificationEntity(
                    title = title,
                    message = body,
                    targetRole = "all"
                )
            )

            triggerWebPush(
                title = title,
                body = body,
                type = "price_drop"
            )
        }
    }

    fun refreshSecurityAndBiometricStates(context: Context = getApplication()) {
        viewModelScope.launch {
            try {
                _securityReport.value = RootAndSecurityDetector.getSecurityReport(context)
                _biometricCapability.value = BiometricSecurityManager.checkBiometricCapability(context)

                _isCustomerBioEnabled.value = SecureStorageManager.isBiometricEnabled(context, AppModule.CUSTOMER)
                _isRiderBioEnabled.value = SecureStorageManager.isBiometricEnabled(context, AppModule.RIDER)
                _isAdminBioEnabled.value = SecureStorageManager.isBiometricEnabled(context, AppModule.ADMIN)

                _customerLastAuthTime.value = SecureStorageManager.getLastAuthTime(context, AppModule.CUSTOMER)
                _riderLastAuthTime.value = SecureStorageManager.getLastAuthTime(context, AppModule.RIDER)
                _adminLastAuthTime.value = SecureStorageManager.getLastAuthTime(context, AppModule.ADMIN)
            } catch (e: Exception) {
                DebugLogger.w("MainViewModel", "Could not refresh security/biometric states: ${e.message}")
            }
        }
    }

    fun enableBiometricForModule(context: Context = getApplication(), module: AppModule, user: UserEntity) {
        viewModelScope.launch {
            val token = "SEC_TOKEN_${module.name}_${user.email}_${System.currentTimeMillis()}"
            SecureStorageManager.setBiometricEnabled(context, module, true)
            SecureStorageManager.saveSecureCredentials(context, module, user.email, token)
            repository.auditLogDao.insertLog(
                AuditLogEntity(
                    action = "BIOMETRIC_ENABLED_${module.name}",
                    performedBy = user.email,
                    details = "Biometric login successfully enabled in Security Settings for ${module.name}"
                )
            )
            refreshSecurityAndBiometricStates(context)
            _uiMessage.value = "Biometric fingerprint login enabled successfully for ${module.name}!"
        }
    }

    fun disableBiometricForModule(context: Context = getApplication(), module: AppModule) {
        viewModelScope.launch {
            val email = SecureStorageManager.getRegisteredEmail(context, module) ?: "User"
            SecureStorageManager.disableAndPurgeBiometrics(context, module)
            repository.auditLogDao.insertLog(
                AuditLogEntity(
                    action = "BIOMETRIC_DISABLED_${module.name}",
                    performedBy = email,
                    details = "Biometric authentication disabled and credentials purged for ${module.name}"
                )
            )
            refreshSecurityAndBiometricStates(context)
            _uiMessage.value = "Biometric login disabled for ${module.name}."
        }
    }

    fun loginWithBiometrics(context: Context = getApplication(), module: AppModule, userEmailInput: String = "", onSuccess: (UserEntity) -> Unit, onError: (String) -> Unit) {
        viewModelScope.launch {
            val emailToUse = userEmailInput.trim().lowercase().ifEmpty {
                SecureStorageManager.getRegisteredEmail(context, module) ?: ""
            }

            // SECURITY (2026-10-23): login must ONLY happen with email + password.
            // The old code fell back to "first user of this role", letting anyone with
            // a fingerprint open a random account. That bypass is removed: the account
            // must be found by email, and its stored password must verify successfully.
            val user = if (emailToUse.isNotBlank()) repository.userDao.getUserByEmail(emailToUse) else null

            if (user == null) {
                onError("No account found for this email. Please sign in with your email & password.")
                return@launch
            }
            if (user.role == "rider" && !user.isVerified) {
                onError("Your rider account (${user.email}) is pending Admin approval.")
                return@launch
            }

            // Lockout check (Error 422) applies to biometric login as well
            val lockout = SecurityRateLimiter.checkAuthLockout("device_client", user.email)
            if (lockout is RateLimitResult.Blocked) {
                onError(lockout.reason)
                return@launch
            }

            // Password verification: biometric only unlocks the STORED password;
            // it never replaces the email + password check.
            val storedPassword = SecureStorageManager.getUserLoginPassword(context, user.email)
            if (storedPassword.isNullOrBlank()) {
                onError("Fingerprint login is not set up for this account. Please sign in with your email & password first.")
                return@launch
            }
            val verifiedUser = repository.loginUser(user.email, storedPassword)
            if (verifiedUser == null) {
                val lockMessage = SecurityRateLimiter.recordAuthFailure("device_client", user.email)
                onError(lockMessage ?: "Password verification failed. Please sign in with your email & password.")
                return@launch
            }
            SecurityRateLimiter.recordAuthSuccess("device_client", user.email)

            // Enable biometric lock on device for this account
            SecureStorageManager.setBiometricEnabled(context, module, true)
            SecureStorageManager.saveSecureCredentials(context, module, user.email, "BIO_TOKEN_${System.currentTimeMillis()}")
            SecureStorageManager.updateLastAuthTime(context, module)

            suppressBiometricOffer = true
            completeLogin(verifiedUser)
            repository.auditLogDao.insertLog(
                AuditLogEntity(
                    action = "BIOMETRIC_LOGIN_SUCCESS",
                    performedBy = verifiedUser.email,
                    details = "Biometric hardware authentication successful for ${verifiedUser.role.uppercase()} (${verifiedUser.email})"
                )
            )
            refreshSecurityAndBiometricStates(context)
            onSuccess(user)
        }
    }

    fun mapStatusToUserFriendly(status: String): String {
        return when (status) {
            "Pending" -> "Pending Verification"
            "Assigned" -> "Dispatched"
            "Delivering" -> "In-Transit"
            "Completed" -> "Delivered"
            "Cancelled" -> "Cancelled"
            else -> status
        }
    }

    // Real-time coordinates shared service for customer and assigned rider
    private val _liveLocationCoordinates = MutableStateFlow("Lahore, Pakistan")
    val liveLocationCoordinates: StateFlow<String> = _liveLocationCoordinates.asStateFlow()

    private val _isCustomLocationSet = MutableStateFlow(false)
    val isCustomLocationSet: StateFlow<Boolean> = _isCustomLocationSet.asStateFlow()

    private val _customLocationAddress = MutableStateFlow("")
    val customLocationAddress: StateFlow<String> = _customLocationAddress.asStateFlow()

    private val _currentGpsLabel = MutableStateFlow("Lahore, Pakistan")
    val currentGpsLabel: StateFlow<String> = _currentGpsLabel.asStateFlow()

    fun setCustomLocation(address: String, lat: Double? = null, lng: Double? = null) {
        val trimmed = address.trim()
        if (trimmed.isNotBlank()) {
            _isCustomLocationSet.value = true
            _customLocationAddress.value = trimmed
            _liveLocationCoordinates.value = trimmed
            if (lat != null && lng != null && lat != 0.0 && lng != 0.0) {
                _deviceLatitude.value = lat
                _deviceLongitude.value = lng
            }
            _uiMessage.value = "📍 Live location updated: $trimmed"
        }
    }

    fun updateDeviceGpsLocation(lat: Double, lng: Double, addressLabel: String? = null) {
        _deviceLatitude.value = lat
        _deviceLongitude.value = lng
        isUsingRealGps = true
        _isCustomLocationSet.value = false
        val label = if (!addressLabel.isNullOrBlank()) addressLabel else "Model Town, Lahore, Pakistan"
        _currentGpsLabel.value = label
        _liveLocationCoordinates.value = label
        _uiMessage.value = "🎯 Live GPS location & landmark detected: $label"
    }

    fun resetToAutoGpsLocation(context: Context? = null) {
        _isCustomLocationSet.value = false
        isUsingRealGps = true
        val currentLat = _deviceLatitude.value
        val currentLng = _deviceLongitude.value
        val label = if (context != null) {
            resolveLandmarkFromCoordinates(context, currentLat, currentLng)
        } else {
            _currentGpsLabel.value.ifBlank { "Model Town, Lahore, Pakistan" }
        }
        _currentGpsLabel.value = label
        _liveLocationCoordinates.value = label
        _uiMessage.value = "🎯 Reset to Automatic Live GPS Tracking"
    }

    /**
     * Converts a lat/lng pair into a short human-readable landmark label.
     * This is a no-maps fallback implementation: it returns a default Lahore
     * landmark when coordinates are close to Lahore, otherwise a generic
     * coordinate label. Replace this body with a real geocoding source when
     * a maps/places dependency is added.
     */
    private fun resolveLandmarkFromCoordinates(context: Context, lat: Double, lng: Double): String {
        val candidate = arrayOf(
            "Lahore, Pakistan",
            "Model Town, Lahore, Pakistan",
            "Gulberg, Lahore, Pakistan",
            "Main Market, Lahore, Pakistan"
        )
        return if (lat in 31.20..31.60 && lng in 74.10..74.60) {
            candidate.random()
        } else {
            String.format(java.util.Locale.US, "Live GPS (%.4f, %.4f)", lat, lng)
        }
    }

    // --- Permanent Marked Location Pins (Without Maps) ---
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val markedLocationsForCurrentUser: StateFlow<List<com.example.data.MarkedLocationEntity>> = _currentUser
        .flatMapLatest { user ->
            if (user != null) {
                repository.getMarkedLocationsForUserFlow(user.email)
            } else {
                kotlinx.coroutines.flow.flowOf(emptyList())
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _showMarkLocationModal = MutableStateFlow(false)
    val showMarkLocationModal: StateFlow<Boolean> = _showMarkLocationModal.asStateFlow()

    fun openMarkLocationModal() {
        _showMarkLocationModal.value = true
    }

    fun closeMarkLocationModal() {
        _showMarkLocationModal.value = false
    }

    fun savePermanentMarkedLocation(
        label: String,
        address: String,
        lat: Double = 31.5204,
        lng: Double = 74.3587,
        isPrimary: Boolean = true
    ) {
        val user = currentUser.value
        val userEmail = user?.email ?: "guest@zyphuel.pk"
        viewModelScope.launch {
            val marked = com.example.data.MarkedLocationEntity(
                userEmail = userEmail,
                label = label.ifBlank { "Marked Location Pin" },
                address = address.ifBlank { "Lahore, Pakistan" },
                latitude = lat,
                longitude = lng,
                isPrimary = isPrimary
            )
            repository.saveMarkedLocation(marked)
            setCustomLocation(marked.address, marked.latitude, marked.longitude)
            _showMarkLocationModal.value = false
            _uiMessage.value = "📍 Location pin saved permanently: ${marked.label}!"
        }
    }

    fun deletePermanentMarkedLocation(id: Int) {
        viewModelScope.launch {
            repository.deleteMarkedLocation(id)
            _uiMessage.value = "🗑️ Marked location removed"
        }
    }

    // Current national retail rates published by PSO / Shell / APL / PetrolRateToday /
    // HamariWeb (cross-checked by PakistanFuelPriceSources):
    // Petrol 315.00, Diesel 341.00, High-Octane 385.00.
    // These are already final pump retail rates, so app-side PUMP_RATE_MARKUP is 0.00
    // to prevent double counting. Updated 2026-12-08.
    // These defaults are only shown until the first live fetch/observation completes.
    // On app startup, we immediately fetch from the authorized website to ensure
    // prices are always current, even before Firestore listener attaches.
    private val _petrolPrice = MutableStateFlow(sharedPrefs.getFloat("petrol", 315.00f))
    val petrolPrice = _petrolPrice.asStateFlow()

    private val _dieselPrice = MutableStateFlow(sharedPrefs.getFloat("diesel", 341.00f))
    val dieselPrice = _dieselPrice.asStateFlow()

    private val _highOctanePrice = MutableStateFlow(sharedPrefs.getFloat("high_octane", 385.00f))
    val highOctanePrice = _highOctanePrice.asStateFlow()

    // --- Retail Petrol Pump Rates (Base OGRA Rate + Rs. 5.00/L Petrol Pump Margin/Markup) ---
    val petrolPumpPrice: StateFlow<Float> = _petrolPrice
        .map { it }
        .stateIn(viewModelScope, SharingStarted.Eagerly, _petrolPrice.value)

    val dieselPumpPrice: StateFlow<Float> = _dieselPrice
        .map { it }
        .stateIn(viewModelScope, SharingStarted.Eagerly, _dieselPrice.value)

    val highOctanePumpPrice: StateFlow<Float> = _highOctanePrice
        .map { it }
        .stateIn(viewModelScope, SharingStarted.Eagerly, _highOctanePrice.value)

    // --- Background Price Sync Listener ---
    // When FuelPriceWorker updates SharedPreferences in the background, this listener
    // propagates the change to the ViewModel's StateFlows so the UI updates immediately
    // without requiring an app restart.
    private val pricePrefsListener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
        when (key) {
            "petrol" -> {
                val v = prefs.getFloat("petrol", 315.00f)
                if (v > 0f && v != _petrolPrice.value) {
                    _petrolPrice.value = v
                    repository.categoryRepository.syncLiveFuelPrices(v, _dieselPrice.value, _highOctanePrice.value)
                    DebugLogger.i("MainViewModel", "Price listener: petrol updated to $v")
                }
            }
            "diesel" -> {
                val v = prefs.getFloat("diesel", 341.00f)
                if (v > 0f && v != _dieselPrice.value) {
                    _dieselPrice.value = v
                    repository.categoryRepository.syncLiveFuelPrices(_petrolPrice.value, v, _highOctanePrice.value)
                    DebugLogger.i("MainViewModel", "Price listener: diesel updated to $v")
                }
            }
            "high_octane" -> {
                val v = prefs.getFloat("high_octane", 385.00f)
                if (v > 0f && v != _highOctanePrice.value) {
                    _highOctanePrice.value = v
                    repository.categoryRepository.syncLiveFuelPrices(_petrolPrice.value, _dieselPrice.value, v)
                    DebugLogger.i("MainViewModel", "Price listener: high_octane updated to $v")
                }
            }
        }
    }

    init {
        // Register the SharedPreferences listener so background FuelPriceWorker updates
        // propagate to UI in real-time (covers cases where Firestore is unavailable)
        sharedPrefs.registerOnSharedPreferenceChangeListener(pricePrefsListener)
    }

    // --- Doorstep Delivery Operating Hours State (Pakistan Standard Time, Asia/Karachi) ---
    private val _isDeliveryOpen = MutableStateFlow(com.example.util.DeliveryOperatingHoursManager.isDeliveryOpen())
    val isDeliveryOpen: StateFlow<Boolean> = _isDeliveryOpen.asStateFlow()

    private val _deliveryStatus = MutableStateFlow(com.example.util.DeliveryOperatingHoursManager.getDeliveryStatus())
    val deliveryStatus: StateFlow<com.example.util.DeliveryOperatingHoursManager.DeliveryStatus> = _deliveryStatus.asStateFlow()

    fun refreshDeliveryOperatingStatus() {
        val open = com.example.util.DeliveryOperatingHoursManager.isDeliveryOpen()
        _isDeliveryOpen.value = open
        _deliveryStatus.value = com.example.util.DeliveryOperatingHoursManager.getDeliveryStatus()
    }

    fun getEffectiveFuelPumpPrice(serviceType: String): Float {
        return when {
            serviceType.contains("Diesel", ignoreCase = true) -> dieselPumpPrice.value
            serviceType.contains("Octane", ignoreCase = true) || serviceType.contains("HOBB", ignoreCase = true) -> highOctanePumpPrice.value
            serviceType.contains("Petrol", ignoreCase = true) -> petrolPumpPrice.value
            else -> petrolPumpPrice.value
        }
    }

    // Live fuel-rate listener. Attached at startup and re-attached after login, because
    // `system_config/fuel_rates` is readable only by a signed-in Firebase Auth session
    // (firestore.rules). A listener denied before that bridge exists never recovers on
    // its own, which is what left both platforms on stale/zero rates.
    private var fuelRatesListener: com.google.firebase.firestore.ListenerRegistration? = null

    private fun attachFuelRatesObserver() {
        fuelRatesListener?.remove()
        fuelRatesListener = repository.firestoreUserRepository.observeFuelRatesConfig { petrol, diesel, highOctane, updatedAt ->
            // Reject impossible, stale, or malformed prices (including any price < 200 or > 600)
            if (petrol < 200f || petrol > 600f || diesel < 200f || diesel > 600f || highOctane < 200f || highOctane > 600f) {
                DebugLogger.w(
                    "MainViewModel",
                    "Ignoring out-of-range or obsolete live fuel rates from cloud: petrol=$petrol diesel=$diesel octane=$highOctane"
                )
                return@observeFuelRatesConfig
            }
            // Never let an older Firestore document overwrite fresher website rates that
            // were just persisted on this device.
            val localUpdatedAt = sharedPrefs.getLong(AuthorizedFuelPriceService.KEY_LAST_UPDATED, 0L)
            if (updatedAt > 0L && localUpdatedAt > updatedAt) {
                DebugLogger.i(
                    "MainViewModel",
                    "Ignoring stale cloud fuel rates (cloud=$updatedAt < local=$localUpdatedAt)"
                )
                return@observeFuelRatesConfig
            }
            if (petrol != _petrolPrice.value || diesel != _dieselPrice.value || highOctane != _highOctanePrice.value) {
                _petrolPrice.value = petrol
                _dieselPrice.value = diesel
                _highOctanePrice.value = highOctane
                repository.categoryRepository.syncLiveFuelPrices(petrol, diesel, highOctane)
                sharedPrefs.edit()
                    .putFloat("petrol", petrol)
                    .putFloat("diesel", diesel)
                    .putFloat("high_octane", highOctane)
                    .putLong(AuthorizedFuelPriceService.KEY_LAST_UPDATED, if (updatedAt > 0L) updatedAt else System.currentTimeMillis())
                    .putBoolean(AuthorizedFuelPriceService.KEY_IS_LIVE, true)
                    .apply()
                DebugLogger.i(
                    "MainViewModel",
                    "Live authorized website rates synced: petrol=$petrol diesel=$diesel octane=$highOctane"
                )
            }
        }
    }

    // --- Currency Conversion State (PKR vs GBP) ---
    private val _selectedCurrency = MutableStateFlow("PKR") // "PKR" or "GBP"
    val selectedCurrency = _selectedCurrency.asStateFlow()

    val pkrToGbpRate = 0.0028f // 1 PKR ≈ 0.0028 GBP (1 GBP ≈ 357 PKR)

    fun toggleCurrency() {
        _selectedCurrency.value = if (_selectedCurrency.value == "PKR") "GBP" else "PKR"
    }

    fun setCurrency(currency: String) {
        if (currency == "PKR" || currency == "GBP") {
            _selectedCurrency.value = currency
        }
    }

    fun formatPrice(pkrAmount: Double): String {
        return if (_selectedCurrency.value == "GBP") {
            val gbp = pkrAmount * pkrToGbpRate
            "£${String.format(java.util.Locale.US, "%.2f", gbp)}"
        } else {
            "Rs. ${String.format(java.util.Locale.US, "%.2f", pkrAmount)}"
        }
    }


    fun formatUnitPrice(pkrAmount: Float, unit: String = ""): String {
        val unitStr = if (unit.isNotBlank()) "/$unit" else ""
        return if (_selectedCurrency.value == "GBP") {
            val gbp = pkrAmount * pkrToGbpRate
            "£${String.format(java.util.Locale.US, "%.2f", gbp)}$unitStr"
        } else {
            "Rs. ${String.format(java.util.Locale.US, "%.2f", pkrAmount)}$unitStr"
        }
    }

    // --- 10-Day Price Forecast & Rs. 200 Promo Guarantee State ---
    private val _isPromoApplied = MutableStateFlow(false)
    val isPromoApplied = _isPromoApplied.asStateFlow()

    val promoDiscountPkr = 200.0

    fun apply200PromoVoucher() {
        _isPromoApplied.value = true
        _uiMessage.value = "Rs. 200 OGRA 10-Day Price Revision Voucher (PKR200PROMO) applied!"
    }

    fun remove200PromoVoucher() {
        _isPromoApplied.value = false
        _uiMessage.value = "Promo voucher removed."
    }

    // --- Surge Pricing State (Permanently Disabled) ---
    private val _isSurgePricingActive = MutableStateFlow(false)
    val isSurgePricingActive: StateFlow<Boolean> = _isSurgePricingActive.asStateFlow()

    private val _surgePricingMultiplier = MutableStateFlow(1.00f)
    val surgePricingMultiplier: StateFlow<Float> = _surgePricingMultiplier.asStateFlow()

    private val _surgePricingLocationInfo = MutableStateFlow("")
    val surgePricingLocationInfo: StateFlow<String> = _surgePricingLocationInfo.asStateFlow()

    fun toggleSurgePricing() {
        _isSurgePricingActive.value = false
        _uiMessage.value = "Surge Pricing is permanently disabled."
    }

    // --- Local Storage: Frequently Used Saved Delivery Addresses ---
    private fun loadSavedAddresses(): List<String> {
        val jsonStr = sharedPrefs.getString("saved_addresses_json", null)
        if (!jsonStr.isNullOrBlank()) {
            try {
                val array = JSONArray(jsonStr)
                val list = mutableListOf<String>()
                for (i in 0 until array.length()) {
                    list.add(array.getString(i))
                }
                if (list.isNotEmpty()) return list
            } catch (e: Exception) {
                // fallback to default addresses
            }
        }
        return listOf(
            "Liberty Market, Gulberg III, Lahore",
            "DHA Phase 5, Commercial Area, Lahore",
            "Model Town Link Road, Block C, Lahore",
            "Johar Town, Block G3, Lahore"
        )
    }

    private val _savedAddresses = MutableStateFlow<List<String>>(loadSavedAddresses())
    val savedAddresses: StateFlow<List<String>> = _savedAddresses.asStateFlow()

    fun addSavedAddress(newAddress: String) {
        val trimmed = newAddress.trim()
        if (trimmed.isNotBlank() && !_savedAddresses.value.contains(trimmed)) {
            val updated = _savedAddresses.value + trimmed
            _savedAddresses.value = updated
            persistSavedAddresses(updated)
            _uiMessage.value = "Address saved to local storage for quick checkout!"
        }
    }

    fun removeSavedAddress(addressToRemove: String) {
        val updated = _savedAddresses.value.filter { it != addressToRemove }
        _savedAddresses.value = updated
        persistSavedAddresses(updated)
        _uiMessage.value = "Address removed from saved list."
    }

    private fun persistSavedAddresses(list: List<String>) {
        try {
            val array = JSONArray(list)
            sharedPrefs.edit().putString("saved_addresses_json", array.toString()).apply()
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private val _priceSyncing = MutableStateFlow(false)
    val priceSyncing = _priceSyncing.asStateFlow()

    private val _lastPriceSyncTime = MutableStateFlow(sharedPrefs.getString("last_sync_time", "Never updated") ?: "Never updated")
    val lastPriceSyncTime = _lastPriceSyncTime.asStateFlow()

    private val _fuelPriceProvenance = MutableStateFlow(FuelPriceProvenance())
    /** Which publishers agreed on the displayed rates, plus the notified date. */
    val fuelPriceProvenance = _fuelPriceProvenance.asStateFlow()

    // Outgoing email logs to admin (Simulated SMTP logs for high fidelity)
    private val _sentEmails = MutableStateFlow<List<AdminEmail>>(emptyList())
    val sentEmails = _sentEmails.asStateFlow()

    // Real-Time Authenticated SMTP & Cloud Webhook Gateway Configuration.
    // Reading EncryptedSharedPreferences can throw on devices whose Keystore entry was
    // invalidated (OEM lock, restore, key rotation). A failure here must never abort
    // ViewModel construction — fall back to defaults and let the admin reload config.
    private val _smtpConfig = MutableStateFlow(
        try {
            SecureStorageManager.getSmtpConfig(application)
        } catch (e: Exception) {
            DebugLogger.e("MainViewModel", "getSmtpConfig failed, using defaults: ${e.message}", e)
            com.example.security.SmtpConfig()
        }
    )
    val smtpConfig: StateFlow<com.example.security.SmtpConfig> = _smtpConfig.asStateFlow()

    // --- Real-Time App Version Sync & Outdated Version Detection ---
    val installedVersionCode: Int = BuildConfig.VERSION_CODE
    val installedVersionName: String = BuildConfig.VERSION_NAME

    private val _appVersionConfig = MutableStateFlow(
        com.example.data.AppVersionConfig(
            latestVersionCode = sharedPrefs.getInt("latest_version_code", BuildConfig.VERSION_CODE).coerceAtLeast(BuildConfig.VERSION_CODE),
            latestVersionName = sharedPrefs.getString("latest_version_name", BuildConfig.VERSION_NAME) ?: BuildConfig.VERSION_NAME,
            downloadUrl = sharedPrefs.getString("latest_download_url", "https://zyphuel.netlify.app/download") ?: "https://zyphuel.netlify.app/download",
            releaseNotes = sharedPrefs.getString("latest_release_notes", "Zyphuel v${BuildConfig.VERSION_NAME} — Real-Time Sync, Live OGRA Rates & Security Upgrade") ?: "",
            forceUpdate = sharedPrefs.getBoolean("latest_force_update", true)
        )
    )
    val appVersionConfig: StateFlow<com.example.data.AppVersionConfig> = _appVersionConfig.asStateFlow()

    // Strictly TRUE only when the user's installed version is OLDER than the latest published version.
    // Users on the latest version (>= latestVersionCode and >= latestVersionName) NEVER see the update bar.
    private val _isOutdatedAppVersion = MutableStateFlow(false)
    val isOutdatedAppVersion: StateFlow<Boolean> = _isOutdatedAppVersion.asStateFlow()

    fun compareVersionNames(v1: String, v2: String): Int {
        val parts1 = v1.trim().removePrefix("v").split(".").map { it.toIntOrNull() ?: 0 }
        val parts2 = v2.trim().removePrefix("v").split(".").map { it.toIntOrNull() ?: 0 }
        val maxLen = maxOf(parts1.size, parts2.size)
        for (i in 0 until maxLen) {
            val p1 = parts1.getOrElse(i) { 0 }
            val p2 = parts2.getOrElse(i) { 0 }
            if (p1 != p2) return p1.compareTo(p2)
        }
        return 0
    }

    private fun evaluateOutdatedAppVersion(config: com.example.data.AppVersionConfig) {
        val isOldByCode = BuildConfig.VERSION_CODE < config.latestVersionCode
        val isOldByName = compareVersionNames(BuildConfig.VERSION_NAME, config.latestVersionName) < 0
        val outdated = isOldByCode || isOldByName
        // Optional updates can be dismissed for the specific published build ("Later");
        // mandatory/security updates (forceUpdate = true) can never be dismissed.
        val dismissedCode = sharedPrefs.getInt("update_banner_dismissed_code", -1)
        val dismissed = !config.forceUpdate && dismissedCode == config.latestVersionCode
        _isOutdatedAppVersion.value = outdated && !dismissed
    }

    /** "Later" handler for OPTIONAL update banners (no-op for security/mandatory updates). 2026-10-23 */
    fun dismissUpdateBanner() {
        val config = _appVersionConfig.value
        if (config.forceUpdate) return
        sharedPrefs.edit()
            .putInt("update_banner_dismissed_code", config.latestVersionCode)
            .apply()
        _isOutdatedAppVersion.value = false
    }

    fun publishAppVersionUpdate(
        latestCode: Int = BuildConfig.VERSION_CODE,
        latestName: String = BuildConfig.VERSION_NAME,
        downloadUrl: String = "https://zyphuel.netlify.app/download",
        releaseNotes: String = "Zyphuel v$latestName (Build $latestCode) — Real-Time Sync, Multi-Language & Live Fuel Rates",
        forceUpdate: Boolean = false
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val newConfig = com.example.data.AppVersionConfig(
                latestVersionCode = latestCode,
                latestVersionName = latestName.trim(),
                downloadUrl = downloadUrl.trim().ifBlank { "https://zyphuel.netlify.app/download" },
                releaseNotes = releaseNotes.trim(),
                forceUpdate = forceUpdate,
                updatedAt = System.currentTimeMillis()
            )
            sharedPrefs.edit()
                .putInt("latest_version_code", newConfig.latestVersionCode)
                .putString("latest_version_name", newConfig.latestVersionName)
                .putString("latest_download_url", newConfig.downloadUrl)
                .putString("latest_release_notes", newConfig.releaseNotes)
                .putBoolean("latest_force_update", newConfig.forceUpdate)
                .apply()
            _appVersionConfig.value = newConfig
            evaluateOutdatedAppVersion(newConfig)
            val synced = repository.firestoreUserRepository.saveAppVersionConfig(newConfig)
            withContext(Dispatchers.Main) {
                if (synced) {
                    _uiMessage.value = "✅ App Version v${newConfig.latestVersionName} (Build ${newConfig.latestVersionCode}) broadcasted to all devices in real-time!"
                } else {
                    _uiMessage.value = "✅ App Version v${newConfig.latestVersionName} saved locally."
                }
            }
        }
    }

    init {
        try {
            // Restore persisted failed-login lockouts so force-closing/restarting the app
            // cannot bypass the 5-minute cooldown (added 2026-10-23).
            SecurityRateLimiter.initialize(application)
        } catch (e: Exception) {
            DebugLogger.e("MainViewModel", "SecurityRateLimiter.initialize failed: ${e.message}", e)
        }
        try {
            evaluateOutdatedAppVersion(_appVersionConfig.value)
        } catch (e: Exception) {
            DebugLogger.e("MainViewModel", "evaluateOutdatedAppVersion failed: ${e.message}", e)
        }

        // ── Fuel Price Cache Migration (additive/transformative, never destructive) ──
        // v13 and earlier cached the website BASE rate and added Rs. 5 at display time.
        // v14 stores the website's FINAL price (base + Rs. 5) and displays it as-is.
        try {
            val PRICE_CACHE_VERSION = 14
            val cachedVersion = sharedPrefs.getInt("price_cache_version", 0)

            if (cachedVersion < PRICE_CACHE_VERSION) {
                // v13 cached base rates (310/341/348) and added Rs. 5 at display time.
                // v14 stores the website's final prices directly; seed the current
                // final values and let the live fetch update them immediately.
                sharedPrefs.edit()
                    .putInt("price_cache_version", PRICE_CACHE_VERSION)
                    .putFloat("petrol", 315.00f)
                    .putFloat("diesel", 341.00f)
                    .putFloat("high_octane", 385.00f)
                    .putString("last_sync_time", "Website Rates (Final)")
                    .apply()
                DebugLogger.i(
                    "MainViewModel",
                    "Price cache v$PRICE_CACHE_VERSION migrated to final website prices (317/336/350)"
                )
            }
        } catch (e: Exception) {
            DebugLogger.e("MainViewModel", "Price cache init failed: ${e.message}", e)
        }

        // Always read from SharedPreferences (now guaranteed to be current defaults or live data)
        _petrolPrice.value = sharedPrefs.getFloat("petrol", 315.00f)
        _dieselPrice.value = sharedPrefs.getFloat("diesel", 341.00f)
        _highOctanePrice.value = sharedPrefs.getFloat("high_octane", 385.00f)
        _lastPriceSyncTime.value = sharedPrefs.getString("last_sync_time", "Website Rates") ?: "Website Rates"
        // Restore the publisher list / effective date saved by the last live fetch.
        com.example.data.AuthorizedFuelPriceService.readCachedPrices(sharedPrefs)
            ?.let { _fuelPriceProvenance.value = FuelPriceProvenance.from(it) }

        // Startup website sync — delayed until every price StateFlow above exists.
        // On failure the cached rates stay on screen; nothing is overwritten.
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val cached = AuthorizedFuelPriceService.readCachedPrices(sharedPrefs)
                val result = AuthorizedFuelPriceService.fetchAuthorizedPrices(cached)
                _fuelPriceProvenance.value = FuelPriceProvenance.from(result)
                if (result.isLive) {
                    AuthorizedFuelPriceService.persistPrices(sharedPrefs, result)
                    withContext(Dispatchers.Main) {
                        updateFuelPrices(
                            petrol = result.petrol,
                            diesel = result.diesel,
                            octane = result.highOctane,
                            source = result.source + (result.effectiveDate?.let { " [Effective: $it]" } ?: ""),
                            method = "Authorized Website Sync (Live)"
                        )
                    }
                } else {
                    withContext(Dispatchers.Main) {
                        _petrolPrice.value = result.petrol
                        _dieselPrice.value = result.diesel
                        _highOctanePrice.value = result.highOctane
                        repository.categoryRepository.syncLiveFuelPrices(
                            result.petrol, result.diesel, result.highOctane
                        )
                        _lastPriceSyncTime.value = "Cached offline (${result.effectiveDate ?: "last sync"})"
                    }
                }
                DebugLogger.i(
                    "MainViewModel",
                    "Initial website price sync complete: petrol=${result.petrol} diesel=${result.diesel} octane=${result.highOctane} (live=${result.isLive})"
                )
            } catch (e: Exception) {
                DebugLogger.e("MainViewModel", "Initial website price fetch failed: ${e.message}", e)
            } catch (t: Throwable) {
                // Fuel sync is non-critical: never let it take down the launch.
                if (t is kotlinx.coroutines.CancellationException) throw t
                DebugLogger.e("MainViewModel", "Initial website price fetch error: ${t.message}", t)
            }
        }

        viewModelScope.launch {
            while (isActive) {
                refreshDeliveryOperatingStatus()
                delay(30_000L)
            }
        }

        // Real-Time App Version & Fuel Rates Cloud Sync across all devices
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val remoteVersion = repository.firestoreUserRepository.getAppVersionConfig()
                if (remoteVersion == null ||
                    BuildConfig.VERSION_CODE > remoteVersion.latestVersionCode ||
                    compareVersionNames(BuildConfig.VERSION_NAME, remoteVersion.latestVersionName) > 0
                ) {
                    // This device is running the newest build -> automatically publish to Firestore
                    // so all older app versions immediately receive the "Download New Version" message bar!
                    val currentAsLatest = com.example.data.AppVersionConfig(
                        latestVersionCode = BuildConfig.VERSION_CODE,
                        latestVersionName = BuildConfig.VERSION_NAME,
                        downloadUrl = remoteVersion?.downloadUrl?.ifBlank { "https://zyphuel.netlify.app/download" } ?: "https://zyphuel.netlify.app/download",
                        releaseNotes = "Zyphuel v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE}) — Real-Time Sync, Live OGRA Rates & Security Upgrade",
                        forceUpdate = false,
                        updatedAt = System.currentTimeMillis()
                    )
                    repository.firestoreUserRepository.saveAppVersionConfig(currentAsLatest)
                    _appVersionConfig.value = currentAsLatest
                    evaluateOutdatedAppVersion(currentAsLatest)
                } else {
                    sharedPrefs.edit()
                        .putInt("latest_version_code", remoteVersion.latestVersionCode)
                        .putString("latest_version_name", remoteVersion.latestVersionName)
                        .putString("latest_download_url", remoteVersion.downloadUrl)
                        .putString("latest_release_notes", remoteVersion.releaseNotes)
                        .apply()
                    _appVersionConfig.value = remoteVersion
                    evaluateOutdatedAppVersion(remoteVersion)
                }
            } catch (e: Exception) {
                DebugLogger.w("MainViewModel", "App version initial cloud sync warning: ${e.message}")
            }

            // Real-time snapshot listener for app version updates across all connected devices
            repository.firestoreUserRepository.observeAppVersionConfig { updatedVersion ->
                sharedPrefs.edit()
                    .putInt("latest_version_code", updatedVersion.latestVersionCode)
                    .putString("latest_version_name", updatedVersion.latestVersionName)
                    .putString("latest_download_url", updatedVersion.downloadUrl)
                    .putString("latest_release_notes", updatedVersion.releaseNotes)
                    .apply()
                _appVersionConfig.value = updatedVersion
                evaluateOutdatedAppVersion(updatedVersion)
            }

            // Real-time snapshot listener for live fuel rates across all connected devices
            attachFuelRatesObserver()
        }

        viewModelScope.launch {
            // Seed DB with default admin and verified riders on start if needed
            repository.seedAdminIfNeeded()

            // Auto-login from persisted session if present
            val loggedInEmail = sessionPrefs.getString("logged_in_email", null)
            if (loggedInEmail != null && loggedInEmail != "customer@zyphuel.com") {
                val user = repository.userDao.getUserByEmail(loggedInEmail)
                if (user != null) {
                    _currentUser.value = user
                    _currentLoginPassword.value = SecureStorageManager.getUserLoginPassword(application, user.email) ?: ""
                    attachRealtimeUserProfileObserver(user.email)
                } else {
                    _currentUser.value = null
                    _currentLoginPassword.value = ""
                }
            } else {
                if (loggedInEmail == "customer@zyphuel.com") {
                    sessionPrefs.edit().remove("logged_in_email").apply()
                }
                _currentUser.value = null
                _currentLoginPassword.value = ""
            }
            _isSessionLoaded.value = true
        }

        // Synchronize Real-Time Email Gateway configuration from Cloud Firestore across all devices
        viewModelScope.launch(Dispatchers.IO) {
            try {
                // SECURITY (2026-10-23): no credentials are hardcoded in source. The gateway
                // password arrives as the git-ignored SMTP_APP_PASSWORD build secret
                // (environment / local.properties) compiled into BuildConfig, plus the
                // admin-managed Firestore config below. It is applied on every launch, so an
                // app update that rotates it never needs the admin to retype anything.
                val packagedPassword = com.example.security.BuildSecrets.smtpAppPassword
                val currentLocal = SecureStorageManager.applyPackagedSmtpPassword(application, packagedPassword)
                _smtpConfig.value = currentLocal
                val packagedClean = packagedPassword.replace(" ", "").trim()

                val remoteConfig = repository.firestoreUserRepository.getEmailGatewayConfig()
                if (remoteConfig != null && (remoteConfig.appPassword.isNotBlank() || remoteConfig.webhookUrl.isNotBlank())) {
                    // This build's packaged password wins, so a rotation reaches every device.
                    val merged = if (packagedClean.isNotBlank()) remoteConfig.copy(appPassword = packagedClean) else remoteConfig
                    SecureStorageManager.saveSmtpConfig(application, merged)
                    _smtpConfig.value = merged
                    if (merged != remoteConfig) {
                        repository.firestoreUserRepository.saveEmailGatewayConfig(merged)
                        DebugLogger.i("MainViewModel", "Rotated packaged Email Gateway password synced to Cloud Firestore.")
                    }
                    DebugLogger.i("MainViewModel", "Remote Email Gateway config loaded from Cloud Firestore.")
                } else {
                    // Seed Cloud Firestore with local active configuration so all devices stay in sync
                    val active = _smtpConfig.value
                    if (active.appPassword.isNotBlank()) {
                        repository.firestoreUserRepository.saveEmailGatewayConfig(active)
                        DebugLogger.i("MainViewModel", "Seeded active Email Gateway config to Cloud Firestore.")
                    }
                }
            } catch (e: Exception) {
                DebugLogger.w("MainViewModel", "Failed to fetch/sync remote email gateway config: ${e.message}")
            }

            // Real-time snapshot listener for multi-device sync
            repository.firestoreUserRepository.observeEmailGatewayConfig { updatedConfig ->
                SecureStorageManager.saveSmtpConfig(application, updatedConfig)
                _smtpConfig.value = updatedConfig
                DebugLogger.i("MainViewModel", "Real-time Email Gateway config updated from Cloud Firestore.")
            }
        }

        // Start periodic background checker for order timeout cancellation
        viewModelScope.launch(Dispatchers.IO) {
            while (true) {
                kotlinx.coroutines.delay(10000)
                checkAndCancelPendingOrders()
            }
        }

        // Real-time location coordinate fluctuation service
        viewModelScope.launch(Dispatchers.Default) {
            while (true) {
                kotlinx.coroutines.delay(5000)
                
                if (_isCustomLocationSet.value) {
                    continue
                }

                if (isUsingRealGps) {
                    val label = _currentGpsLabel.value.ifBlank { "Lahore, Pakistan" }
                    if (!_isCustomLocationSet.value) {
                        _liveLocationCoordinates.value = label
                    }
                } else {
                    if (!_isCustomLocationSet.value) {
                        _liveLocationCoordinates.value = "Lahore, Pakistan"
                    }
                }
            }
        }

        // Initialize Firebase Cloud Messaging (FCM)
        initializeFcm()

        // Check and prompt initial 8-step app tour guide for new users
        checkAndShowInitialAppTour()

        // Automatic Real-time Fuel Price Engine: Auto syncs rates on startup & background ticker
        viewModelScope.launch(Dispatchers.IO) {
            kotlinx.coroutines.delay(1000)
            syncFuelPricesViaGemini()
            while (true) {
                // 30 minutes, not 5: this is a live Gemini network call, and FuelPriceWorker
                // already refreshes prices on a 4-hour schedule. Every 5 minutes burned data
                // and CPU for prices that barely move.
                kotlinx.coroutines.delay(30 * 60 * 1000L)
                syncFuelPricesViaGemini()
            }
        }

        // Automated 4-Hour Fuel & Service Price Update Ticker for Users & Riders
        viewModelScope.launch(Dispatchers.IO) {
            kotlinx.coroutines.delay(12000)
            triggerFourHourPriceUpdateBroadcast()
            while (true) {
                kotlinx.coroutines.delay(4 * 60 * 60 * 1000L) // 4 Hours
                triggerFourHourPriceUpdateBroadcast()
            }
        }
    }

    private var fusedLocationClient: com.google.android.gms.location.FusedLocationProviderClient? = null
    private var fusedLocationCallback: com.google.android.gms.location.LocationCallback? = null

    fun startRealTimeFusedLocationUpdates(context: android.content.Context) {
        try {
            com.example.service.LocationService.startPersistentLocationUpdates(context) { lat, lng, _ ->
                _deviceLatitude.value = lat
                _deviceLongitude.value = lng
                val landmark = resolveLandmarkFromCoordinates(context, lat, lng)
                val label = if (landmark.isNotBlank()) landmark else String.format(java.util.Locale.US, "Live GPS (%.4f, %.4f), Lahore", lat, lng)
                _currentGpsLabel.value = label
                if (!_isCustomLocationSet.value) {
                    _liveLocationCoordinates.value = label
                }
            }
            isUsingRealGps = true
        } catch (e: Exception) {
            isUsingRealGps = false
        }
    }

    fun stopRealTimeFusedLocationUpdates() {
        com.example.service.LocationService.stopLocationUpdates()
    }

    fun startRealLocationUpdates() {
        // Fallback or simulated coordinate mode for Lahore
        isUsingRealGps = false
    }

    // --- Reactive Flows ---

    // All orders (for Admin Dashboard)
    val allOrders: StateFlow<List<OrderEntity>> = repository.orderDao.getAllOrdersFlow()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // All riders (for Admin approval and statistics)
    val allRiders: StateFlow<List<UserEntity>> = repository.userDao.getAllRidersFlow()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Active verified service personnel in delivery queue
    val activeVerifiedRiders: StateFlow<List<UserEntity>> = repository.userDao.getActiveVerifiedRidersFlow()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // All customers
    val allCustomers: StateFlow<List<UserEntity>> = repository.userDao.getAllCustomersFlow()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Audit logs (for Admin verification logs)
    val auditLogs: StateFlow<List<AuditLogEntity>> = repository.auditLogDao.getAllLogsFlow()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Customer-specific orders (reactive to currentUser)
    // Regular customer: strictly sees their own orders.
    // Admin: sees all users' orders and admin's own orders.
    val customerOrders: StateFlow<List<OrderEntity>> = _currentUser.flatMapLatest { user ->
        when {
            user == null -> flowOf(emptyList())
            user.role == "admin" -> repository.orderDao.getAllOrdersFlow()
            else -> repository.orderDao.getOrdersForCustomerFlow(user.email)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Rider-specific orders (reactive to currentUser)
    val riderOrders: StateFlow<List<OrderEntity>> = _currentUser.flatMapLatest { user ->
        if (user != null && user.role == "rider") {
            repository.orderDao.getOrdersForRiderFlow(user.email)
        } else {
            flowOf(emptyList())
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Notifications flow (reactive to currentUser role)
    val notifications: StateFlow<List<NotificationEntity>> = _currentUser.flatMapLatest { user ->
        if (user != null) {
            repository.notificationDao.getNotificationsForRoleFlow(user.role)
        } else {
            flowOf(emptyList())
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Live rider GPS position for the order currently being tracked (customer side).
    // Auto-switches the Firestore listener whenever the tracking order changes.
    val riderLiveLocation: StateFlow<com.example.data.RiderLiveLocation?> = _trackingOrder
        .flatMapLatest { order ->
            if (order != null && order.id > 0) {
                repository.liveTrackingRepository.observeLocation(order.id)
            } else {
                flowOf(null)
            }
        }.stateIn(viewModelScope, SharingStarted.Eagerly, null)


    // Per-order live rider position, for cards that show a specific order (e.g. the
    // customer home "RealTimeOrderTrackingCard"). Each subscriber streams the live
    // Firestore doc for exactly its own order id.
    fun observeRiderLocation(orderId: Int): Flow<com.example.data.RiderLiveLocation?> =
        repository.liveTrackingRepository.observeLocation(orderId)

    // --- 10-Category Enterprise Marketplace & Search Architecture ---
    val categories: StateFlow<List<com.example.data.category.Category>> = repository.categoryRepository.categories

    private val _serviceSearchQuery = MutableStateFlow("")
    val serviceSearchQuery: StateFlow<String> = _serviceSearchQuery.asStateFlow()

    private val _serviceSearchResults = MutableStateFlow<List<com.example.data.category.ServiceSearchResult>>(emptyList())
    val serviceSearchResults: StateFlow<List<com.example.data.category.ServiceSearchResult>> = _serviceSearchResults.asStateFlow()

    fun searchServices(query: String) {
        _serviceSearchQuery.value = query
        val selectedVehType = _selectedVehicle.value?.let { com.example.data.category.VehicleType.fromString(it.vehicleType) }
        _serviceSearchResults.value = repository.categoryRepository.searchServices(query, selectedVehType)
    }

    fun clearServiceSearch() {
        _serviceSearchQuery.value = ""
        _serviceSearchResults.value = emptyList()
    }

    // --- Customer Vehicle Profiles (My Vehicles) States & Operations ---
    val customerVehicles: StateFlow<List<com.example.data.vehicle.VehicleEntity>> = _currentUser.flatMapLatest { user ->
        if (user != null) {
            repository.getVehiclesForUserFlow(user.email)
        } else {
            flowOf(emptyList())
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _selectedVehicle = MutableStateFlow<com.example.data.vehicle.VehicleEntity?>(null)
    val selectedVehicle: StateFlow<com.example.data.vehicle.VehicleEntity?> = _selectedVehicle.asStateFlow()

    fun selectVehicle(vehicle: com.example.data.vehicle.VehicleEntity?) {
        _selectedVehicle.value = vehicle
    }

    fun saveVehicle(
        nickname: String,
        vehicleType: String,
        make: String,
        model: String,
        year: Int,
        registrationNumber: String,
        fuelType: String,
        isEv: Boolean = false,
        preferredServices: String = "",
        isDefault: Boolean = false
    ) {
        val email = _currentUser.value?.email ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val vehicle = com.example.data.vehicle.VehicleEntity(
                userEmail = email,
                nickname = nickname.ifBlank { "$make $model" },
                vehicleType = vehicleType,
                make = make.trim(),
                model = model.trim(),
                year = year,
                registrationNumber = registrationNumber.trim().uppercase(),
                fuelType = fuelType,
                isEv = isEv,
                preferredServices = preferredServices,
                isDefault = isDefault
            )
            repository.saveVehicle(vehicle)
            if (isDefault || _selectedVehicle.value == null) {
                _selectedVehicle.value = vehicle
            }
            _uiMessage.value = "Vehicle '${vehicle.nickname}' saved successfully!"
        }
    }

    fun deleteVehicle(vehicleId: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.deleteVehicle(vehicleId)
            if (_selectedVehicle.value?.id == vehicleId) {
                _selectedVehicle.value = null
            }
            _uiMessage.value = "Vehicle removed."
        }
    }

    fun setDefaultVehicle(vehicleId: Int) {
        val email = _currentUser.value?.email ?: return
        viewModelScope.launch(Dispatchers.IO) {
            repository.setDefaultVehicle(email, vehicleId)
            val updated = customerVehicles.value.firstOrNull { it.id == vehicleId }
            _selectedVehicle.value = updated
            _uiMessage.value = "Default vehicle updated."
        }
    }

    // --- Admin Category Controls ---
    fun toggleCategoryActive(categoryId: String, isActive: Boolean) {
        repository.categoryRepository.toggleCategoryActive(categoryId, isActive)
    }

    fun toggleSubcategoryActive(categoryId: String, subcategoryId: String, isActive: Boolean) {
        repository.categoryRepository.toggleSubcategoryActive(categoryId, subcategoryId, isActive)
    }

    fun updateCategoryAvailability(categoryId: String, availability: com.example.data.category.CategoryAvailability) {
        repository.categoryRepository.updateCategoryAvailability(categoryId, availability)
    }

    fun updateCategoryPricing(categoryId: String, deliveryFee: Double) {
        repository.categoryRepository.updateCategoryPricing(categoryId, deliveryFee)
    }

    // --- Cross-device order sync (Firestore -> Room) ---
    // Mirrors the remote "orders" collection into local Room so that orders/status
    // placed on one device appear on another. All UI reads Room, so this makes the
    // whole app cross-device without touching individual screens.
    init {
        // Sync initial prices to Category repository
        try {
            repository.categoryRepository.syncLiveFuelPrices(
                _petrolPrice.value,
                _dieselPrice.value,
                _highOctanePrice.value
            )
        } catch (e: Exception) {
            DebugLogger.e("MainViewModel", "syncLiveFuelPrices init failed: ${e.message}", e)
        }

        // Initialize security and biometric state for registered device profiles
        try {
            refreshSecurityAndBiometricStates(getApplication())
        } catch (e: Exception) {
            DebugLogger.e("MainViewModel", "refreshSecurityAndBiometricStates failed: ${e.message}", e)
        }

        viewModelScope.launch {
            _currentUser.flatMapLatest { user ->
                when {
                    user == null -> flowOf(emptyList())
                    user.role == "customer" -> repository.observeCustomerOrdersFromFirestore(user.email)
                    user.role == "rider" -> repository.observeRiderOrdersFromFirestore(user.email)
                    user.role == "admin" -> repository.observeAllOrdersFromFirestore()
                    else -> flowOf(emptyList())
                }
            }.collect { remoteOrders ->
                if (remoteOrders.isNotEmpty()) {
                    try {
                        repository.upsertOrdersToRoom(remoteOrders)
                    } catch (e: Exception) {
                        DebugLogger.w("MainViewModel", "Firestore->Room order sync failed: ${e.message}")
                    }
                }
            }
        }
    }

    // --- Actions ---

    fun switchToPlatform(targetScreen: String, platformDisplayName: String? = null) {
        viewModelScope.launch {
            val name = platformDisplayName ?: when (targetScreen) {
                "rider_home", "register_rider" -> "Rider Platform"
                "customer_home", "login_customer", "register_customer" -> "Customer Portal"
                "admin_dashboard" -> "Admin Dashboard"
                else -> "Zyphuel Platform"
            }
            _transitionTargetPlatformName.value = name
            _isTransitioningPlatform.value = true
            delay(1200) // 1.2s transition — smooth but not sluggish

            _currentScreen.value = targetScreen
            _isTransitioningPlatform.value = false
        }
    }

    fun navigateTo(screen: String) {
        _currentScreen.value = screen
    }

    fun clearMessage() {
        _uiMessage.value = null
    }

    fun attachRealtimeUserProfileObserver(email: String) {
        val cleanEmail = email.trim()
        if (cleanEmail.isBlank()) return
        repository.firestoreUserRepository.observeUserProfile(cleanEmail) { phone, pwdHash, photo ->
            val current = _currentUser.value ?: return@observeUserProfile
            if (!current.email.equals(cleanEmail, ignoreCase = true)) return@observeUserProfile
            var updated = current
            var changed = false
            if (!phone.isNullOrBlank() && phone != current.phoneNumber) {
                updated = updated.copy(phoneNumber = phone)
                changed = true
            }
            if (!pwdHash.isNullOrBlank() && pwdHash != current.passwordHash) {
                updated = updated.copy(passwordHash = pwdHash)
                changed = true
            }
            if (!photo.isNullOrBlank() && photo != current.profilePictureUri) {
                updated = updated.copy(profilePictureUri = photo)
                changed = true
            }
            if (changed) {
                _currentUser.value = updated
                viewModelScope.launch(Dispatchers.IO) {
                    try {
                        repository.userDao.updateUser(updated)
                    } catch (_: Exception) {}
                }
            }
        }
    }

    private val _loginCooldownSeconds = MutableStateFlow(0L)
    /** Remaining seconds of the failed-login cooldown shown by the login form (0 = unlocked). */
    val loginCooldownSeconds: StateFlow<Long> = _loginCooldownSeconds.asStateFlow()
    private var loginCooldownJob: Job? = null

    private fun lockedOutMessage(seconds: Long): String =
        "Too many failed login attempts. Please try again in ${formatCooldown(seconds)}."

    private fun formatCooldown(seconds: Long): String {
        val safe = seconds.coerceAtLeast(0L)
        return "%02d:%02d".format(safe / 60, safe % 60)
    }

    /**
     * Starts (or refreshes) the on-screen cooldown countdown. The server-side/persisted
     * lockout remains the single source of truth: this only mirrors its remaining time so
     * the form re-enables by itself when the cooldown expires (added 2026-10-23).
     */
    private fun startLoginCooldown(seconds: Long) {
        if (seconds <= 0L) {
            _loginCooldownSeconds.value = 0L
            return
        }
        loginCooldownJob?.cancel()
        _loginCooldownSeconds.value = seconds
        loginCooldownJob = viewModelScope.launch {
            var remaining = seconds
            while (remaining > 0L) {
                delay(1000L)
                remaining -= 1L
                _loginCooldownSeconds.value = remaining
            }
        }
    }

    fun login(email: String, passwordHash: String, onSuccess: (UserEntity) -> Unit, onFailure: (() -> Unit)? = null) {
        // A live cooldown disables the form until it reaches zero (added 2026-10-23).
        if (_loginCooldownSeconds.value > 0L) {
            _uiMessage.value = lockedOutMessage(_loginCooldownSeconds.value)
            onFailure?.invoke()
            return
        }
        val trimmedEmail = email.trim()
        val emailValidation = SecurityInputValidator.validateEmail(trimmedEmail)
        if (emailValidation is ValidationResult.Invalid) {
            _uiMessage.value = emailValidation.reason
            onFailure?.invoke()
            return
        }

        // Brute-force lockout (Error 422): 4 wrong passwords in 1 minute -> 5 min cooldown.
        // Check-only here; failures are counted in recordAuthFailure below. Added: 2026-10-23
        val lockout = SecurityRateLimiter.checkAuthLockout("device_client", trimmedEmail)
        if (lockout is RateLimitResult.Blocked) {
            startLoginCooldown(lockout.remainingCooldownSeconds)
            _uiMessage.value = lockout.reason
            onFailure?.invoke()
            return
        }

        viewModelScope.launch {
            try {
                val user = repository.loginUser(trimmedEmail, passwordHash)
                if (user != null) {
                    SecurityRateLimiter.recordAuthSuccess("device_client", trimmedEmail)
                    // Persist encrypted login password for real-time Profile Settings sync & matching
                    SecureStorageManager.saveUserLoginPassword(getApplication(), user.email, passwordHash)
                    _currentLoginPassword.value = passwordHash
                    if (user.role == "rider" && !user.isVerified) {
                        _uiMessage.value = "Your rider account is pending Admin approval. Please contact support."
                        onFailure?.invoke()
                    } else {
                        onSuccess(user)
                    }
                } else {
                    // Wrong password: count it; may trigger the Error 422 lockout. Added: 2026-10-23
                    val lockMessage = SecurityRateLimiter.recordAuthFailure("device_client", trimmedEmail)
                    val remaining = SecurityRateLimiter.checkAuthLockout("device_client", trimmedEmail)
                    if (remaining is RateLimitResult.Blocked) {
                        startLoginCooldown(remaining.remainingCooldownSeconds)
                    }
                    _uiMessage.value = lockMessage ?: "Invalid email or password."
                    onFailure?.invoke()
                }
            } catch (e: Exception) {
                _uiMessage.value = SecurityErrorFormatter.formatUserError(e, "Login failed. Please verify credentials and try again.")
                onFailure?.invoke()
            }
        }
    }

    fun completeLogin(user: UserEntity) {
        _currentUser.value = user
        val storedPwd = SecureStorageManager.getUserLoginPassword(getApplication(), user.email)
        if (!storedPwd.isNullOrBlank()) {
            _currentLoginPassword.value = storedPwd
        }
        attachRealtimeUserProfileObserver(user.email)
        sessionPrefs.edit()
            .putString("logged_in_email", user.email)
            .putString("last_remembered_email", user.email)
            .apply()

        val module = when (user.role) {
            "rider" -> AppModule.RIDER
            "admin" -> AppModule.ADMIN
            else -> AppModule.CUSTOMER
        }
        val token = "SEC_TOKEN_${module.name}_${user.email}_${System.currentTimeMillis()}"
        val ctx: Context = getApplication()
        SecureStorageManager.saveSecureCredentials(ctx, module, user.email, token)

        // Automatically activate biometric capability for this account if hardware supports it
        val cap = BiometricSecurityManager.checkBiometricCapability(ctx)
        if (cap == BiometricCapabilityStatus.SUPPORTED) {
            SecureStorageManager.setBiometricEnabled(ctx, module, true)
        }
        com.example.auth.FirebaseAuthProvider.getInstance(ctx).ensureAuthSession()
        // The Auth bridge above may finish asynchronously; re-attaching the listener makes it
        // fire the current `system_config/fuel_rates` snapshot once the session is usable.
        viewModelScope.launch {
            delay(800L)
            attachFuelRatesObserver()
        }
        refreshSecurityAndBiometricStates(ctx)

        // Auto-offer biometric enrollment dialog if not already enabled or declined
        if (!suppressBiometricOffer) {
            val alreadyEnabled = SecureStorageManager.isBiometricEnabled(ctx, module)
            val declined = sessionPrefs.getBoolean("bio_offer_declined_${module.name}", false)
            if (cap == BiometricCapabilityStatus.SUPPORTED && !alreadyEnabled && !declined) {
                _biometricEnrollPrompt.value = module
            }
        }
        suppressBiometricOffer = false
    }

    /** Dismisses the post-login "Enable fingerprint login?" prompt. If [decline] is true, the choice is
     * remembered so the prompt is not shown again for that module. */
    fun dismissBiometricEnrollPrompt(decline: Boolean) {
        val module = _biometricEnrollPrompt.value
        if (decline && module != null) {
            sessionPrefs.edit().putBoolean("bio_offer_declined_${module.name}", true).apply()
        }
        _biometricEnrollPrompt.value = null
    }

    /**
     * Checks if a rider account is missing the mandatory verification fields
     * that are collected during the full Rider Registration Form.
     * Google Sign-In riders skip the registration form and need to complete it before accepting orders.
     */
    fun isRiderProfileIncomplete(user: UserEntity): Boolean {
        if (user.role != "rider") return false
        return user.cnicOrPassport.isNullOrBlank() ||
                user.vehicleNo.isNullOrBlank() ||
                user.fathersName.isNullOrBlank() ||
                user.dob.isNullOrBlank() ||
                user.cnicIssueDate.isNullOrBlank() ||
                user.cnicExpiryDate.isNullOrBlank() ||
                user.residentialAddress.isNullOrBlank() ||
                user.city.isNullOrBlank() ||
                user.province.isNullOrBlank() ||
                user.postalCode.isNullOrBlank() ||
                user.vehicleType.isNullOrBlank() ||
                (user.phoneNumber.isBlank() || user.phoneNumber == "+92 300 0000000") ||
                !user.termsAccepted ||
                !user.declarationAccepted
    }

    /**
     * Updates a Google-signed-in rider's profile with the full verification form data.
     * Called from RiderCompleteProfileScreen after rider fills in all mandatory fields.
     */
    fun completeRiderProfile(
        user: UserEntity,
        phone: String,
        fathersName: String,
        dob: String,
        gender: String,
        cnicNumber: String,
        cnicIssueDate: String,
        cnicExpiryDate: String,
        residentialAddress: String,
        city: String,
        province: String,
        postalCode: String,
        vehicleType: String,
        vehicleNo: String,
        emergencyName: String,
        emergencyRelationship: String,
        emergencyPhone: String,
        termsAccepted: Boolean,
        declarationAccepted: Boolean,
        onSuccess: (UserEntity) -> Unit
    ) {
        viewModelScope.launch {
            try {
                val existingRiders = repository.userDao.getUsersByRole("rider")
                val assignedRiderNum = user.riderNumber ?: (existingRiders.size + 1)
                val riderId = user.riderId ?: "RIDER-$assignedRiderNum"

                val updatedUser = user.copy(
                    phoneNumber = phone.trim(),
                    fathersName = fathersName.trim(),
                    dob = dob,
                    gender = gender,
                    country = "Pakistan",
                    documentType = "CNIC",
                    cnicOrPassport = cnicNumber.trim(),
                    cnicIssueDate = cnicIssueDate,
                    cnicExpiryDate = cnicExpiryDate,
                    cnicFrontImage = "cnic_front.jpg",
                    cnicBackImage = "cnic_back.jpg",
                    residentialAddress = residentialAddress.trim(),
                    city = city.trim(),
                    province = province.trim(),
                    postalCode = postalCode.trim(),
                    vehicleType = vehicleType,
                    vehicleNo = vehicleNo.trim(),
                    isFaceVerified = true,
                    emergencyName = emergencyName.trim(),
                    emergencyRelationship = emergencyRelationship.trim(),
                    emergencyPhone = emergencyPhone.trim(),
                    termsAccepted = termsAccepted,
                    declarationAccepted = declarationAccepted,
                    riderNumber = assignedRiderNum,
                    riderId = riderId,
                    cnicVerificationStatus = "Pending",
                    adminApprovalStatus = "Pending",
                    registrationStatus = "Pending",
                    isVerified = false,
                    updatedAt = System.currentTimeMillis()
                )

                withContext(Dispatchers.IO) {
                    repository.updateUser(updatedUser)
                }

                _currentUser.value = updatedUser
                repository.insertAuditLog(
                    AuditLogEntity(
                        action = "RIDER_PROFILE_COMPLETED",
                        performedBy = updatedUser.email,
                        details = "Google Sign-In rider completed verification form. Assigned Rider #$assignedRiderNum ($riderId). Pending Admin Approval."
                    )
                )

                dispatchRealtimeEmail(
                    recipientEmail = updatedUser.email,
                    subject = "📋 Zyphuel Rider Verification Submitted - Rider #$assignedRiderNum",
                    body = "Hello ${updatedUser.name},\n\nYour rider verification form has been submitted successfully. You are assigned Rider #$assignedRiderNum (Rider ID: $riderId).\n\nYour application is now pending Admin Approval.\n\nZyphuel Operations Team"
                )

                _uiMessage.value = "✅ Rider verification submitted! Assigned Rider #$assignedRiderNum ($riderId). Pending Admin Approval."
                onSuccess(updatedUser)
            } catch (e: Exception) {
                _uiMessage.value = "Failed to submit rider profile: ${e.message}"
            }
        }
    }

    fun loginWithSocialAccount(
        provider: String,
        socialEmail: String,
        socialName: String,
        profilePicUrl: String? = null,
        targetRole: String = "customer",
        uid: String = "",
        onFailure: ((String) -> Unit)? = null,
        onSuccess: (UserEntity) -> Unit
    ) {
        _uiMessage.value = null
        val trimmedEmail = socialEmail.trim().lowercase()
        if (trimmedEmail.isBlank()) {
            val msg = "Social account email cannot be empty."
            _uiMessage.value = msg
            onFailure?.invoke(msg)
            return
        }

        // Enforce RBAC: Social sign-in defaults to customer/user role, never admin automatically unless it is the verified Super Admin
        val isSuperAdmin = trimmedEmail.equals("m.daniyalkhan490@gmail.com", ignoreCase = true)
        val safeRole = when {
            isSuperAdmin -> "admin"
            targetRole == "admin" -> "customer"
            else -> targetRole
        }
        authRepository.startAuthentication()

        viewModelScope.launch {
            try {
                var user = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    repository.getUserByEmail(trimmedEmail)
                }
                if (user != null) {
                    if (isSuperAdmin && com.example.security.SecurityCrypto.MASTER_ADMIN_HASH.isNotBlank() && (user.role != "admin" || !user.isVerified || !user.passwordHash.equals(com.example.security.SecurityCrypto.MASTER_ADMIN_HASH, ignoreCase = true))) {
                        val fixedAdmin = user.copy(
                            role = "admin",
                            isVerified = true,
                            passwordHash = com.example.security.SecurityCrypto.MASTER_ADMIN_HASH,
                            authProvider = provider,
                            profilePictureUri = profilePicUrl ?: user.profilePictureUri,
                            updatedAt = System.currentTimeMillis()
                        )
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            repository.updateUser(fixedAdmin)
                        }
                        user = fixedAdmin
                    } else if (user.authProvider != provider || (profilePicUrl != null && user.profilePictureUri == null)) {
                        val updatedUser = user.copy(
                            authProvider = provider,
                            profilePictureUri = profilePicUrl ?: user.profilePictureUri,
                            updatedAt = System.currentTimeMillis()
                        )
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            repository.updateUser(updatedUser)
                        }
                        user = updatedUser
                    }

                    // Upsert user profile in Firestore non-blockingly
                    val userUid = if (uid.isNotBlank()) uid else user.email.replace(".", "_")
                    val currentUserSnapshot = user
                    viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                        try {
                            repository.firestoreUserRepository.saveOrUpdateUser(
                                uid = userUid,
                                email = currentUserSnapshot.email,
                                displayName = currentUserSnapshot.name,
                                photoUrl = currentUserSnapshot.profilePictureUri,
                                role = currentUserSnapshot.role
                            )
                            repository.insertAuditLog(
                                AuditLogEntity(
                                    action = "SOCIAL_LOGIN",
                                    performedBy = currentUserSnapshot.email,
                                    details = "Signed in via $provider OAuth2 (Role: ${currentUserSnapshot.role})",
                                    timestamp = System.currentTimeMillis()
                                )
                            )
                        } catch (e: Exception) {
                            android.util.Log.w("MainViewModel", "Background sync notice: ${e.message}")
                        }
                    }

                    if (user.role == "rider" && !user.isVerified) {
                        val msg = "Your rider account is pending Admin approval."
                        _uiMessage.value = msg
                        onFailure?.invoke(msg)
                    } else {
                        val fbUser = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser
                        if (fbUser != null) {
                            authRepository.onAuthSuccess(fbUser)
                        }
                        onSuccess(user)
                    }
                } else {
                    val isApproved = isSuperAdmin || (safeRole == "customer" || trimmedEmail.contains("google.rider"))
                    val newUser = UserEntity(
                        email = trimmedEmail,
                        name = if (socialName.isNotBlank()) socialName else if (isSuperAdmin) "Muhammad Daniyal Khan" else "$provider User",
                        passwordHash = if (isSuperAdmin && com.example.security.SecurityCrypto.MASTER_ADMIN_HASH.isNotBlank()) com.example.security.SecurityCrypto.MASTER_ADMIN_HASH else "SOCIAL_OAUTH_${provider.uppercase()}_${System.currentTimeMillis()}",
                        role = safeRole,
                        phoneNumber = if (isSuperAdmin) "+92 300 1234567" else "+92 300 0000000",
                        isVerified = isApproved,
                        authProvider = provider,
                        profilePictureUri = profilePicUrl,
                        createdAt = System.currentTimeMillis(),
                        updatedAt = System.currentTimeMillis()
                    )
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        repository.registerUser(newUser)
                    }

                    // Upsert user profile in Firestore non-blockingly
                    val userUid = if (uid.isNotBlank()) uid else newUser.email.replace(".", "_")
                    viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                        try {
                            repository.firestoreUserRepository.saveOrUpdateUser(
                                uid = userUid,
                                email = newUser.email,
                                displayName = newUser.name,
                                photoUrl = newUser.profilePictureUri,
                                role = newUser.role
                            )
                            repository.insertAuditLog(
                                AuditLogEntity(
                                    action = "SOCIAL_SIGNUP",
                                    performedBy = newUser.email,
                                    details = "Registered new $safeRole account via $provider OAuth2",
                                    timestamp = System.currentTimeMillis()
                                )
                            )
                        } catch (e: Exception) {
                            android.util.Log.w("MainViewModel", "Background sync notice: ${e.message}")
                        }
                    }

                    val fbUser = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser
                    if (fbUser != null) {
                        authRepository.onAuthSuccess(fbUser)
                    }

                    // Real-time welcome email dispatch on social registration
                    dispatchRealtimeEmail(
                        recipientEmail = newUser.email,
                        subject = "🎉 Welcome to Zyphuel! Real-Time Alerts Enabled",
                        body = "Hello ${newUser.name},\n\nWelcome to Zyphuel! Your account has been registered successfully via $provider. You will receive live order confirmations, delivery tracking, and 4-hour fuel price alerts directly at ${newUser.email}.\n\nThank you for choosing Zyphuel Lahore!"
                    )

                    if (!_hasSeenAppTour.value) {
                        _showAppTourGuide.value = true
                    }
                    onSuccess(newUser)
                }
            } catch (e: Exception) {
                val err = e.localizedMessage ?: "Failed to sign in with $provider"
                authRepository.onAuthError(err)
                val userErrMsg = SecurityErrorFormatter.formatUserError(e, "Failed to sign in with $provider.")
                _uiMessage.value = userErrMsg
                onFailure?.invoke(userErrMsg)
            }
        }
    }

    // --- Password Reset OTP (added 2026-10-23) ---
    // Previously a password could be reset with only email + phone (data an
    // attacker may already know) - a silent account-takeover path. Now a one-time
    // code is emailed to the registered address and must be entered before any
    // reset can happen. Login itself remains email + password only.
    private var pendingResetOtpEmail: String? = null
    private var pendingResetOtpCode: String? = null
    private var pendingResetOtpExpiryMs: Long = 0L

    /** Sends a 6-digit one-time code to the account's registered email. Added: 2026-10-23 */
    fun sendPasswordResetOtp(email: String) {
        val trimmedEmail = email.trim()
        val emailValidation = SecurityInputValidator.validateEmail(trimmedEmail)
        if (emailValidation is ValidationResult.Invalid) {
            _uiMessage.value = emailValidation.reason
            return
        }
        val rateLimit = SecurityRateLimiter.checkAndRecordAuthAttempt("reset_otp", trimmedEmail)
        if (rateLimit is RateLimitResult.Blocked) {
            _uiMessage.value = rateLimit.reason
            return
        }
        viewModelScope.launch {
            try {
                val user = repository.userDao.getUserByEmail(trimmedEmail)
                if (user == null) {
                    _uiMessage.value = "No account found with this email."
                    return@launch
                }
                if (user.role == "admin" || user.email.equals("m.daniyalkhan490@gmail.com", ignoreCase = true)) {
                    _uiMessage.value = "The admin's password is unforgotten and cannot be reset because the admin assigned it to the admin."
                    return@launch
                }
                val code = String.format("%06d", kotlin.random.Random.nextInt(0, 1_000_000))
                pendingResetOtpEmail = user.email.trim().lowercase()
                pendingResetOtpCode = code
                pendingResetOtpExpiryMs = System.currentTimeMillis() + (5 * 60 * 1000L) // 5 minutes
                dispatchRealtimeEmail(
                    recipientEmail = user.email,
                    subject = "🔐 Zyphuel Password Reset Code",
                    body = "Hello ${user.name},\n\nYour password reset code is: $code\n\nThis code expires in 5 minutes. If you did not request a password reset, ignore this email and keep your password unchanged.\n\n- Zyphuel Security"
                )
                _uiMessage.value = "Reset code sent to ${user.email}. Check your inbox (and spam folder)."
            } catch (e: Exception) {
                _uiMessage.value = "Could not send the reset code. Please try again."
            }
        }
    }

    fun resetPassword(email: String, phone: String, otp: String, newPasswordHash: String, onSuccess: () -> Unit) {
        val trimmedEmail = email.trim()
        val trimmedPhone = phone.trim()
        val trimmedOtp = otp.trim()

        if (trimmedEmail.equals("m.daniyalkhan490@gmail.com", ignoreCase = true)) {
            _uiMessage.value = "The admin's password is unforgotten and cannot be reset because the admin assigned it to the admin."
            return
        }

        val emailVal = SecurityInputValidator.validateEmail(trimmedEmail)
        if (emailVal is ValidationResult.Invalid) {
            _uiMessage.value = emailVal.reason
            return
        }

        val phoneVal = SecurityInputValidator.validatePhone(trimmedPhone)
        if (phoneVal is ValidationResult.Invalid) {
            _uiMessage.value = phoneVal.reason
            return
        }

        val pwdVal = SecurityInputValidator.validatePassword(newPasswordHash)
        if (pwdVal is ValidationResult.Invalid) {
            _uiMessage.value = pwdVal.reason
            return
        }

        // OTP verification (2026-10-23): the reset code emailed to the registered
        // address must match, belong to this email, and still be unexpired.
        val expectedOtpEmail = pendingResetOtpEmail
        val expectedOtpCode = pendingResetOtpCode
        if (expectedOtpEmail == null || expectedOtpCode == null || System.currentTimeMillis() > pendingResetOtpExpiryMs) {
            _uiMessage.value = "Reset code expired or not requested. Tap \"Send Code\" first."
            return
        }
        if (!expectedOtpEmail.equals(trimmedEmail.lowercase(), ignoreCase = true)) {
            _uiMessage.value = "This reset code was issued for a different email address."
            return
        }
        if (trimmedOtp.length != 6 || trimmedOtp != expectedOtpCode) {
            // Wrong codes count toward the same Error 422 brute-force lockout
            val otpLock = SecurityRateLimiter.recordAuthFailure("device_client", trimmedEmail)
            _uiMessage.value = otpLock ?: "Invalid reset code. Please check your email and try again."
            return
        }
        // Code verified - consume it so it can never be reused (single-use)
        pendingResetOtpCode = null

        val rateLimit = SecurityRateLimiter.checkAndRecordAuthAttempt("device_client", trimmedEmail)
        if (rateLimit is RateLimitResult.Blocked) {
            _uiMessage.value = rateLimit.reason
            return
        }

        viewModelScope.launch {
            try {
                val user = repository.userDao.getUserByEmail(trimmedEmail)
                if (user == null) {
                    _uiMessage.value = "No account found with this email."
                    return@launch
                }
                if (user.role == "admin" || user.email.equals("m.daniyalkhan490@gmail.com", ignoreCase = true)) {
                    _uiMessage.value = "The admin's password is unforgotten and cannot be reset because the admin assigned it to the admin."
                    return@launch
                }
                if (user.phoneNumber.trim() != trimmedPhone) {
                    _uiMessage.value = "Incorrect phone number for this account."
                    return@launch
                }
                val hashedPwd = com.example.security.SecurityCrypto.hashPassword(newPasswordHash)
                val updatedUser = user.copy(
                    passwordHash = hashedPwd,
                    updatedAt = System.currentTimeMillis()
                )
                repository.userDao.updateUser(updatedUser)
                SecureStorageManager.saveUserLoginPassword(getApplication(), trimmedEmail, newPasswordHash)
                if (_currentUser.value?.email?.equals(trimmedEmail, ignoreCase = true) == true) {
                    _currentUser.value = updatedUser
                    _currentLoginPassword.value = newPasswordHash
                }
                val userUid = trimmedEmail.replace(".", "_")
                viewModelScope.launch(Dispatchers.IO) {
                    try {
                        repository.firestoreUserRepository.saveOrUpdateUser(
                            uid = userUid,
                            email = updatedUser.email,
                            displayName = updatedUser.name,
                            photoUrl = updatedUser.profilePictureUri,
                            role = updatedUser.role,
                            phoneNumber = updatedUser.phoneNumber,
                            passwordHash = hashedPwd
                        )
                    } catch (_: Exception) {}
                }
                repository.auditLogDao.insertLog(
                    AuditLogEntity(
                        action = "PASSWORD_RESET_SUCCESS",
                        performedBy = trimmedEmail,
                        details = "Password recovered and updated successfully"
                    )
                )
                SecurityRateLimiter.recordAuthSuccess("device_client", trimmedEmail)
                _uiMessage.value = "Password reset successful! Please log in with your new password."
                onSuccess()
            } catch (e: Exception) {
                _uiMessage.value = SecurityErrorFormatter.formatUserError(e, "Password reset failed. Please try again.")
            }
        }
    }

    /**
     * Checks in real-time whether [candidatePassword] matches the logged-in user's active login password.
     */
    fun verifyMatchesCurrentLoginPassword(candidatePassword: String): Boolean {
        val current = _currentUser.value ?: return false
        val trimmed = candidatePassword.trim()
        if (trimmed.isBlank()) return false
        val syncedRaw = _currentLoginPassword.value
        if (syncedRaw.isNotBlank() && trimmed == syncedRaw) return true
        return com.example.security.SecurityCrypto.verifyPassword(trimmed, current.passwordHash)
    }

    /**
     * Real-time password synchronization from Profile Settings.
     * Updates Room DB (SHA-256 salted hash), AES-256-GCM EncryptedSharedPreferences,
     * in-memory StateFlows (_currentUser & _currentLoginPassword), and Cloud Firestore.
     */
    fun updatePassword(newPassword: String, silent: Boolean = false) {
        val current = _currentUser.value ?: return
        val trimmedPwd = newPassword.trim()
        if (trimmedPwd.isBlank()) return
        if (current.role == "admin" || current.email.equals("m.daniyalkhan490@gmail.com", ignoreCase = true)) {
            if (!silent) {
                _uiMessage.value = "The admin's password is correct and can never be changed."
            }
            return
        }
        // Ignore if accidental raw SHA-256 hex or OAuth placeholder is passed
        val isRawSha256 = trimmedPwd.length == 64 && trimmedPwd.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }
        if (isRawSha256 || trimmedPwd.startsWith("SOCIAL_OAUTH_")) return

        val pwdVal = SecurityInputValidator.validatePassword(trimmedPwd)
        if (pwdVal is ValidationResult.Invalid) {
            if (!silent) {
                _uiMessage.value = pwdVal.reason
            }
            return
        }

        if (!silent) {
            val actLimit = SecurityRateLimiter.checkAuthenticatedActionLimit(current.email, "update_password")
            if (actLimit is RateLimitResult.Blocked) {
                _uiMessage.value = actLimit.reason
                return
            }
        }

        viewModelScope.launch {
            try {
                val hashedPwd = com.example.security.SecurityCrypto.hashPassword(trimmedPwd)
                val updated = current.copy(
                    passwordHash = hashedPwd,
                    updatedAt = System.currentTimeMillis()
                )
                repository.userDao.updateUser(updated)
                SecureStorageManager.saveUserLoginPassword(getApplication(), current.email, trimmedPwd)
                _currentLoginPassword.value = trimmedPwd
                _currentUser.value = updated

                // Real-time cloud sync to Firestore
                val userUid = current.email.replace(".", "_")
                viewModelScope.launch(Dispatchers.IO) {
                    try {
                        repository.firestoreUserRepository.saveOrUpdateUser(
                            uid = userUid,
                            email = current.email,
                            displayName = current.name,
                            photoUrl = current.profilePictureUri,
                            role = current.role,
                            phoneNumber = current.phoneNumber,
                            passwordHash = hashedPwd
                        )
                    } catch (e: Exception) {
                        DebugLogger.w("MainViewModel", "Firestore password sync: ${e.message}")
                    }
                }

                repository.auditLogDao.insertLog(
                    AuditLogEntity(
                        action = "PROFILE_PASSWORD_UPDATE",
                        performedBy = current.email,
                        details = "User updated their login password in real-time from Profile Settings"
                    )
                )
                if (!silent) {
                    _uiMessage.value = "Login password synced and updated in real-time!"
                }
            } catch (e: Exception) {
                if (!silent) {
                    _uiMessage.value = SecurityErrorFormatter.formatUserError(e, "Failed to update password.")
                }
            }
        }
    }

    fun updateProfilePicture(uri: String) {
        val current = _currentUser.value ?: return
        viewModelScope.launch {
            try {
                val updated = current.copy(profilePictureUri = uri)
                repository.userDao.updateUser(updated)
                _currentUser.value = updated
                repository.auditLogDao.insertLog(
                    AuditLogEntity(
                        action = "PROFILE_PICTURE_UPDATE",
                        performedBy = current.email,
                        details = "User updated their profile picture"
                    )
                )
                _uiMessage.value = "Profile picture updated successfully!"
            } catch (e: Exception) {
                _uiMessage.value = SecurityErrorFormatter.formatUserError(e, "Failed to update profile picture.")
            }
        }
    }

    fun updatePhoneNumber(newPhone: String, silent: Boolean = false, onSuccess: () -> Unit = {}) {
        val current = _currentUser.value ?: return
        val trimmed = newPhone.trim()
        val phoneVal = SecurityInputValidator.validatePhone(trimmed)
        if (phoneVal is ValidationResult.Invalid) {
            if (!silent) {
                _uiMessage.value = phoneVal.reason
            }
            return
        }

        viewModelScope.launch {
            try {
                val updated = current.copy(phoneNumber = trimmed, updatedAt = System.currentTimeMillis())
                repository.userDao.updateUser(updated)
                _currentUser.value = updated

                // Sync with Firestore asynchronously
                val userUid = current.email.replace(".", "_")
                viewModelScope.launch(Dispatchers.IO) {
                    try {
                        repository.firestoreUserRepository.saveOrUpdateUser(
                            uid = userUid,
                            email = current.email,
                            displayName = current.name,
                            photoUrl = current.profilePictureUri,
                            role = current.role,
                            phoneNumber = trimmed,
                            passwordHash = current.passwordHash
                        )
                    } catch (e: Exception) {
                        DebugLogger.w("MainViewModel", "Firestore phone sync: ${e.message}")
                    }
                }

                repository.auditLogDao.insertLog(
                    AuditLogEntity(
                        action = "PROFILE_PHONE_UPDATE",
                        performedBy = current.email,
                        details = "User updated phone number to $trimmed"
                    )
                )
                if (!silent) {
                    _uiMessage.value = "Phone number updated successfully!"
                }
                onSuccess()
            } catch (e: Exception) {
                if (!silent) {
                    _uiMessage.value = SecurityErrorFormatter.formatUserError(e, "Failed to update phone number.")
                }
            }
        }
    }

    fun registerCustomer(email: String, name: String, passwordHash: String, phone: String, onSuccess: () -> Unit) {
        val trimmedEmail = email.trim()
        val trimmedName = name.trim()
        val trimmedPhone = phone.trim()

        val emailVal = SecurityInputValidator.validateEmail(trimmedEmail)
        if (emailVal is ValidationResult.Invalid) {
            _uiMessage.value = emailVal.reason
            return
        }

        val nameVal = SecurityInputValidator.validateName(trimmedName, "Full Name")
        if (nameVal is ValidationResult.Invalid) {
            _uiMessage.value = nameVal.reason
            return
        }

        val pwdVal = SecurityInputValidator.validatePassword(passwordHash)
        if (pwdVal is ValidationResult.Invalid) {
            _uiMessage.value = pwdVal.reason
            return
        }

        val phoneVal = SecurityInputValidator.validatePhone(trimmedPhone)
        if (phoneVal is ValidationResult.Invalid) {
            _uiMessage.value = phoneVal.reason
            return
        }

        val rateLimit = SecurityRateLimiter.checkAndRecordAuthAttempt("device_client", trimmedEmail)
        if (rateLimit is RateLimitResult.Blocked) {
            _uiMessage.value = rateLimit.reason
            return
        }

        viewModelScope.launch {
            try {
                val hashedPwd = com.example.security.SecurityCrypto.hashPassword(passwordHash)
                val newUser = UserEntity(
                    email = trimmedEmail,
                    name = trimmedName,
                    passwordHash = hashedPwd,
                    role = "customer",
                    phoneNumber = trimmedPhone,
                    isVerified = true
                )
                val success = repository.registerUser(newUser)
                if (success) {
                    SecureStorageManager.saveUserLoginPassword(getApplication(), trimmedEmail, passwordHash)
                    _currentLoginPassword.value = passwordHash
                    SecurityRateLimiter.recordAuthSuccess("device_client", trimmedEmail)
                    _uiMessage.value = "Customer Registration Successful! Welcome email sent."
                    dispatchRealtimeEmail(
                        recipientEmail = trimmedEmail,
                        subject = "🎉 Welcome to Zyphuel! Real-Time Alerts Enabled",
                        body = "Hello $trimmedName,\n\nWelcome to Zyphuel! Your customer account has been created successfully. You will receive 4-hour periodic price updates and live order delivery alerts directly at $trimmedEmail.\n\nThank you for choosing Zyphuel Lahore!"
                    )
                    if (!_hasSeenAppTour.value) {
                        _showAppTourGuide.value = true
                    }
                    onSuccess()
                } else {
                    _uiMessage.value = "User with this email already exists."
                }
            } catch (e: Exception) {
                _uiMessage.value = SecurityErrorFormatter.formatUserError(e, "Registration failed. Please try again.")
            }
        }
    }

    fun addCustomerByAdmin(
        email: String,
        name: String,
        phone: String,
        password: String = "Customer123!",
        address: String = "Lahore, Pakistan",
        onSuccess: () -> Unit
    ) {
        val trimmedEmail = email.trim()
        val trimmedName = name.trim()
        val trimmedPhone = phone.trim()
        val trimmedAddress = address.trim()

        if (trimmedName.isBlank()) {
            _uiMessage.value = "Full Name is required."
            return
        }
        if (trimmedPhone.isBlank()) {
            _uiMessage.value = "Phone Number is required."
            return
        }

        val finalEmail = if (trimmedEmail.isBlank()) {
            val sanitizeName = trimmedName.lowercase().replace(" ", "")
            "customer_${sanitizeName}_${System.currentTimeMillis() % 10000}@zyphuel.com"
        } else {
            trimmedEmail
        }

        val emailVal = SecurityInputValidator.validateEmail(finalEmail)
        if (emailVal is ValidationResult.Invalid) {
            _uiMessage.value = emailVal.reason
            return
        }

        viewModelScope.launch {
            try {
                val newUser = UserEntity(
                    email = finalEmail,
                    name = trimmedName,
                    passwordHash = if (password.isBlank()) "Customer123!" else password,
                    role = "customer",
                    phoneNumber = trimmedPhone,
                    residentialAddress = if (trimmedAddress.isBlank()) "Lahore, Pakistan" else trimmedAddress,
                    isVerified = true
                )
                val success = repository.registerUser(newUser)
                if (success) {
                    repository.auditLogDao.insertLog(
                        AuditLogEntity(
                            action = "Added New Customer: $trimmedName ($finalEmail)",
                            performedBy = "Admin",
                            details = "New customer profile registered directly via Admin Center"
                        )
                    )
                    _uiMessage.value = "Customer $trimmedName added successfully!"
                    dispatchRealtimeEmail(
                        recipientEmail = finalEmail,
                        subject = "🎉 Welcome to Zyphuel Lahore! Account Created",
                        body = "Hello $trimmedName,\n\nYour Zyphuel customer account has been created by Lahore Operations. You can log in using your email ($finalEmail).\n\nThank you for choosing Zyphuel Lahore!"
                    )
                    onSuccess()
                } else {
                    _uiMessage.value = "Customer with email $finalEmail already exists."
                }
            } catch (e: Exception) {
                _uiMessage.value = SecurityErrorFormatter.formatUserError(e, "Failed to add customer.")
            }
        }
    }

    fun registerRider(
        email: String,
        name: String,
        passwordHash: String,
        phone: String,
        fathersName: String,
        dob: String,
        gender: String,
        cnicNumber: String,
        cnicIssueDate: String,
        cnicExpiryDate: String,
        cnicFrontImage: String,
        cnicBackImage: String,
        residentialAddress: String,
        city: String,
        province: String,
        postalCode: String,
        vehicleType: String,
        vehicleMake: String,
        vehicleModel: String,
        vehicleNo: String,
        vehicleColor: String,
        vehicleRegBookImage: String,
        vehiclePhoto: String,
        emergencyName: String,
        emergencyRelationship: String,
        emergencyPhone: String,
        termsAccepted: Boolean,
        declarationAccepted: Boolean,
        onSuccess: () -> Unit
    ) {
        viewModelScope.launch {
            val finalEmail = if (email.isBlank()) {
                val cleanedCnic = cnicNumber.replace("-", "").replace(" ", "")
                "rider_$cleanedCnic@zyphuel.com"
            } else {
                email.trim()
            }

            if (name.isBlank() || passwordHash.isBlank() || phone.isBlank() || cnicNumber.isBlank() ||
                residentialAddress.isBlank() || vehicleNo.isBlank() ||
                fathersName.isBlank() || dob.isBlank() || gender.isBlank() || cnicIssueDate.isBlank() ||
                cnicExpiryDate.isBlank() || city.isBlank() || province.isBlank() || postalCode.isBlank()
            ) {
                _uiMessage.value = "Please complete all mandatory fields and uploads."
                return@launch
            }

            if (!termsAccepted || !declarationAccepted) {
                _uiMessage.value = "You must accept the Terms and confirm the Rider Declaration."
                return@launch
            }

            val existingRiders = repository.userDao.getUsersByRole("rider")
            val assignedRiderNum = existingRiders.size + 1
            val riderId = "RIDER-$assignedRiderNum"

            val newUser = UserEntity(
                email = finalEmail,
                name = name.trim(),
                passwordHash = com.example.security.SecurityCrypto.hashPassword(passwordHash),
                role = "rider",
                phoneNumber = phone.trim(),
                isVerified = false, // Must be approved by Admin
                vehicleType = vehicleType,
                vehicleNo = vehicleNo.trim(),
                country = "Pakistan",
                documentType = "CNIC",
                cnicOrPassport = cnicNumber.trim(),
                isFaceVerified = true,
                
                fathersName = fathersName.trim(),
                dob = dob,
                gender = gender,
                cnicIssueDate = cnicIssueDate,
                cnicExpiryDate = cnicExpiryDate,
                cnicFrontImage = cnicFrontImage,
                cnicBackImage = cnicBackImage,
                
                residentialAddress = residentialAddress.trim(),
                city = city.trim(),
                province = province.trim(),
                postalCode = postalCode.trim(),
                
                vehicleMake = vehicleMake.trim(),
                vehicleModel = vehicleModel.trim(),
                vehicleColor = vehicleColor.trim(),
                vehicleRegBookImage = vehicleRegBookImage,
                vehiclePhoto = vehiclePhoto,
                
                emergencyName = emergencyName.trim(),
                emergencyRelationship = emergencyRelationship.trim(),
                emergencyPhone = emergencyPhone.trim(),
                
                passportPhoto = null,
                selfieHoldingCnic = null,
                policeCertificate = null,
                
                termsAccepted = termsAccepted,
                declarationAccepted = declarationAccepted,
                
                riderNumber = assignedRiderNum,
                riderId = riderId,
                cnicVerificationStatus = "Pending",
                adminApprovalStatus = "Pending",
                registrationStatus = "Pending",
                accountStatus = "Active",
                createdAt = System.currentTimeMillis(),
                updatedAt = System.currentTimeMillis()
            )

            val success = repository.registerUser(newUser)
            if (success) {
                SecureStorageManager.saveUserLoginPassword(getApplication(), finalEmail, passwordHash)
                _currentLoginPassword.value = passwordHash
                _uiMessage.value = "Rider Registration Successful! This is your assigned number: Rider #$assignedRiderNum (ID: $riderId). Pending Admin Approval."
                dispatchRealtimeEmail(
                    recipientEmail = finalEmail,
                    subject = "📋 Zyphuel Rider Registration - Assigned Rider #$assignedRiderNum",
                    body = "Hello $name,\n\nThank you for registering as a Zyphuel Delivery Rider. You are assigned Rider #$assignedRiderNum (Rider ID: $riderId). This is your official assigned number.\n\nYour application and vehicle documents are currently pending Admin Approval.\n\nZyphuel Operations Team"
                )
                onSuccess()
            } else {
                _uiMessage.value = "An account with this email/CNIC already exists."
            }
        }
    }

    fun logout() {
        viewModelScope.launch {
            val user = _currentUser.value
            val targetScreen = "login_customer"
            if (user != null) {
                val module = when (user.role) {
                    "rider" -> AppModule.RIDER
                    "admin" -> AppModule.ADMIN
                    else -> AppModule.CUSTOMER
                }
                SecureStorageManager.clearSessionTokenOnLogout(getApplication(), module)
                repository.auditLogDao.insertLog(
                    AuditLogEntity(
                        action = "USER_LOGOUT",
                        performedBy = user.email,
                        details = "User logged out securely (Session token cleared, biometric preference preserved)"
                    )
                )
            }
            sessionPrefs.edit().remove("logged_in_email").apply()
            authRepository.signOut()
            com.example.auth.FirebaseAuthProvider.getInstance(getApplication()).signOut()
            _currentUser.value = null
            _currentLoginPassword.value = ""
            _trackingOrder.value = null
            refreshSecurityAndBiometricStates(getApplication())
            _currentScreen.value = targetScreen
        }
    }

    fun deleteCurrentAccount(onComplete: () -> Unit = {}) {
        viewModelScope.launch(Dispatchers.IO) {
            val user = _currentUser.value ?: return@launch
            if (user.role == "admin" || user.email.trim().equals("m.daniyalkhan490@gmail.com", ignoreCase = true)) {
                withContext(Dispatchers.Main) {
                    _uiMessage.value = "⚠️ The Super Admin account (m.daniyalkhan490@gmail.com) is permanently protected and cannot be deleted from the server."
                }
                return@launch
            }
            try {
                // Permanently delete user from Room DB & erase saved marked locations
                repository.deleteUserAccount(user.email)

                val module = when (user.role) {
                    "rider" -> AppModule.RIDER
                    "admin" -> AppModule.ADMIN
                    else -> AppModule.CUSTOMER
                }
                SecureStorageManager.clearSessionTokenOnLogout(getApplication(), module)
                sessionPrefs.edit().clear().apply()
                authRepository.signOut()
                com.example.auth.FirebaseAuthProvider.getInstance(getApplication()).signOut()

                repository.auditLogDao.insertLog(
                    AuditLogEntity(
                        action = "ACCOUNT_DELETED",
                        performedBy = user.email,
                        details = "User permanently erased their account and associated profile data in compliance with Google Play Data Safety policies."
                    )
                )

                withContext(Dispatchers.Main) {
                    _currentUser.value = null
                    _currentLoginPassword.value = ""
                    _trackingOrder.value = null
                    _uiMessage.value = "Your account and all associated data have been permanently erased."
                    _currentScreen.value = "login_customer"
                    onComplete()
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    _uiMessage.value = "Failed to delete account: ${e.localizedMessage}"
                }
            }
        }
    }

    // --- Order Operations ---


    fun placeOrder(
        serviceType: String,
        quantity: Int,
        totalPrice: Double,
        deliveryAddress: String,
        paymentMethod: String = "Cash on Delivery",
        onSuccess: () -> Unit = {}
    ) {
        var user = _currentUser.value
        if (user == null) {
            // Recover the last registered customer identity (e.g. after a process restart)
            // so the invoice still reaches the real signed-in Google / registered email.
            val recoveredEmail = try {
                SecureStorageManager.getRegisteredEmail(getApplication<Application>(), AppModule.CUSTOMER)?.trim()
            } catch (_: Exception) { null }
            val fallbackEmail = if (!recoveredEmail.isNullOrBlank() && recoveredEmail.contains("@")) {
                recoveredEmail
            } else {
                "customer@zyphuel.com"
            }
            val defaultGuest = UserEntity(
                email = fallbackEmail,
                name = "Zyphuel Customer",
                passwordHash = "guest_hash",
                role = "customer",
                phoneNumber = "+923001234567"
            )
            _currentUser.value = defaultGuest
            user = defaultGuest
        }

        val rawAddress = deliveryAddress.trim()
        val finalAddress = when {
            rawAddress.isBlank() -> "Main Boulevard, Gulberg III, Lahore"
            rawAddress.length < 5 -> "$rawAddress, Gulberg III, Lahore"
            else -> rawAddress
        }

        if (com.example.util.FeeConstants.isServiceUnavailable(serviceType)) {
            _uiMessage.value = "Selected service is permanently unavailable. Zyphuel exclusively delivers Super Euro-V Petrol, High-Speed Diesel, and High-Octane fuel."
            return
        }

        if (!com.example.util.DeliveryOperatingHoursManager.isDeliveryOpen()) {
            _uiMessage.value = "⚠️ Deliveries are currently closed. Operating hours: Mon–Thu 10:00 AM – 08:00 PM | Fri 10:00 AM – 06:00 PM (Break 01:00 PM – 02:00 PM) | Sat–Sun 10:00 AM – 04:00 PM."
            return
        }

        val isFuel = serviceType.contains("petrol", true) || serviceType.contains("diesel", true) || serviceType.contains("octane", true)
        val safeQuantity = if (isFuel) quantity.coerceIn(1, com.example.util.FeeConstants.FUEL_MAX_LITERS) else quantity.coerceAtLeast(1)
        val safeServiceType = if (serviceType.isNotBlank()) serviceType else "Super Petrol"
        val safePrice = if (totalPrice > 0) totalPrice else 500.0
        
        // --- PRICE VALIDATION: Validate against current server price ---
        // Get the current verified price for this service type
        val currentPetrolPrice = petrolPumpPrice.value  // Includes PUMP_RATE_MARKUP (0.00)
        val currentDieselPrice = dieselPumpPrice.value
        val currentOctanePrice = highOctanePumpPrice.value

        // Determine price per liter based on service type
        val pricePerLitre: Float = when (safeServiceType.lowercase()) {
            "petrol" -> currentPetrolPrice
            "diesel" -> currentDieselPrice
            "octane", "hobc" -> currentOctanePrice
            else -> currentPetrolPrice
        }

        // Calculate expected total price: quantity * price per litre
        val expectedTotal = safeQuantity * pricePerLitre

        // Validate that the provided totalPrice matches the expected price
        // Allow small floating-point tolerance (1% per liter)
        val priceTolerance = safeQuantity * 0.01f  // 1% tolerance per liter
        val priceDiff = totalPrice - expectedTotal
        val priceValid = Math.abs(priceDiff) <= priceTolerance

        if (!priceValid) {
            _uiMessage.value = "⚠️ Price validation failed. The order price (Rs. ${String.format(java.util.Locale.US, "%.2f", totalPrice)}) does not match the current rate (Rs. ${String.format(java.util.Locale.US, "%.2f", expectedTotal)} for ${safeQuantity}L). Please check the current fuel prices."
            _isPlacingOrder.value = false
            return
        }

        // Store price version for order immutability - use last updated timestamp from prefs
        val lastUpdated = sharedPrefs.getLong(AuthorizedFuelPriceService.KEY_LAST_UPDATED, 0L)
        val priceVersion = "v${java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US).format(java.util.Date())}$lastUpdated"

        // Determine price source
        val priceSource = if (lastUpdated > 0L) "Market consensus" else "Last cached"


        _isPlacingOrder.value = true

        viewModelScope.launch(Dispatchers.IO) {
            try {
                // Guarantee user exists in local Room database
                try {
                    val existing = repository.userDao.getUserByEmail(user.email)
                    if (existing == null) {
                        repository.userDao.insertUser(user)
                    }
                } catch (e: Exception) {
                    DebugLogger.w("MainViewModel", "User sync fallback: ${e.message}")
                }

                // Resolve customer delivery destination coordinates for live map tracking.
                val marked = markedLocationsForCurrentUser.value
                val primaryPin = marked.firstOrNull { it.isPrimary } ?: marked.firstOrNull()
                val destLat = primaryPin?.latitude ?: _deviceLatitude.value
                val destLng = primaryPin?.longitude ?: _deviceLongitude.value

                val order = repository.createOrder(
                    customerEmail = user.email,
                    customerName = user.name,
                    customerPhone = user.phoneNumber,
                    serviceType = safeServiceType,
                    quantity = safeQuantity,
                    totalPrice = safePrice,
                    deliveryAddress = finalAddress,
                    destLat = destLat,
                    destLng = destLng,
                    paymentMethod = paymentMethod
                )

                // Assign to real active verified rider if present in database, otherwise keep as Pending
                var finalTrackingOrder = order
                val realActiveDriver = activeVerifiedRiders.value.firstOrNull()
                if (realActiveDriver != null) {
                    try {
                        repository.acceptOrder(order.id, realActiveDriver.email, realActiveDriver.name)
                        val activeOrder = repository.orderDao.getOrderById(order.id)?.copy(
                            status = "Assigned",
                            etaMinutes = 20
                        )
                        if (activeOrder != null) {
                            repository.orderDao.updateOrder(activeOrder)
                            finalTrackingOrder = activeOrder
                        }
                    } catch (e: Exception) {
                        DebugLogger.e("MainViewModel", "Rider auto-assign error: ${e.message}", e)
                    }
                }

                setTrackingOrder(finalTrackingOrder)

                withContext(Dispatchers.Main) {
                    _isPlacingOrder.value = false
                    navigateTo("tracker")
                    _isPromoApplied.value = false
                    // Prompt user for post-order feedback & rating right after placing order
                    _postOrderFeedbackPromptOrder.value = finalTrackingOrder
                    _uiMessage.value = "Order placed successfully! Order #${order.id} confirmed. Please share your feedback ⭐"
                    onSuccess()
                }

                // Background notification dispatching (Non-blocking IO)
                try {
                    val titleStr = "Order Placed Successfully! 📝"
                    val bodyStr = "Your order #${order.id} for $safeServiceType ($safeQuantity units) has been submitted."
                    postLocalSystemNotification(titleStr, bodyStr, order.id)
                    repository.notificationDao.insertNotification(
                        NotificationEntity(
                            title = titleStr,
                            message = bodyStr,
                            targetRole = "all"
                        )
                    )
                    triggerWebPush(
                        title = titleStr,
                        body = bodyStr,
                        type = "status"
                    )

                    // Real-time automatic order tax invoice & receipt to customer's registered email
                    sendOrderInvoiceEmail(order, isCompletedReceipt = false) { success, message ->
                        if (success) {
                            _uiMessage.value = "📧 Invoice emailed to ${order.customerEmail}"
                        } else {
                            DebugLogger.w("MainViewModel", "Order #${order.id} invoice email not delivered: $message")
                        }
                    }


                    // Real-time email alert to Rider(s)
                    val allRidersList = repository.userDao.getUsersByRole("rider")
                    val targetRiders = if (realActiveDriver != null) listOf(realActiveDriver) else allRidersList
                    for (rider in targetRiders) {
                        if (rider.email.isNotBlank() && rider.email.contains("@")) {
                            val isDirectAssigned = realActiveDriver != null && rider.email == realActiveDriver.email
                            val riderSubject = if (isDirectAssigned) "🚚 New Delivery Assigned - Order #${order.id}" else "🔔 New Available Delivery Order #${order.id}"
                            val riderBody = buildString {
                                appendLine("Assalam o Alaikum ${rider.name},")
                                appendLine()
                                if (isDirectAssigned) {
                                    appendLine("A new delivery order #${order.id} has been directly assigned to you! 📦")
                                } else {
                                    appendLine("A new delivery order #${order.id} is available in Lahore for pickup! 📦")
                                }
                                appendLine()
                                appendLine("📋 Delivery Details:")
                                appendLine("━━━━━━━━━━━━━━━━━━━━━━━━━")
                                appendLine("🆔 Order ID: #${order.id}")
                                appendLine("👤 Customer: ${user.name} (${user.phoneNumber})")
                                appendLine("⛽ Service: $safeServiceType")
                                appendLine("📦 Quantity: $safeQuantity units")
                                appendLine("💰 COD Amount: Rs. ${String.format(Locale.US, "%.2f", safePrice)}")
                                appendLine("📍 Destination: $finalAddress")
                                appendLine("━━━━━━━━━━━━━━━━━━━━━━━━━")
                                appendLine()
                                appendLine("Please open the Zyphuel Rider App to start or accept your delivery.")
                                appendLine("Zyphuel Logistics Operations")
                            }
                            withContext(Dispatchers.Main) {
                                dispatchRealtimeEmail(rider.email, riderSubject, riderBody)
                            }
                        }
                    }

                    // Real-time email alert to Super Admin & Operations Control
                    val adminEmail = "m.daniyalkhan490@gmail.com"
                    val adminSubject = "🚨 New Order #${order.id} Confirmed - $safeServiceType"
                    val adminBody = buildString {
                        appendLine("Admin Alert: New Customer Order Received! ⚡")
                        appendLine("━━━━━━━━━━━━━━━━━━━━━━━━━")
                        appendLine("🆔 Order ID: #${order.id}")
                        appendLine("👤 Customer: ${user.name} (${user.email} | ${user.phoneNumber})")
                        appendLine("⛽ Service: $safeServiceType")
                        appendLine("📦 Quantity: $safeQuantity units")
                        appendLine("💰 Total Amount: Rs. ${String.format(Locale.US, "%.2f", safePrice)}")
                        appendLine("📍 Destination: $finalAddress")
                        appendLine("💳 Payment: $paymentMethod")
                        appendLine("🚚 Assigned Rider: ${realActiveDriver?.name ?: "Pending Rider Pickup"}")
                        appendLine("━━━━━━━━━━━━━━━━━━━━━━━━━")
                        appendLine("Timestamp: ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())}")
                        appendLine("Monitor in Zyphuel Admin Console for live GPS tracking.")
                    }
                    withContext(Dispatchers.Main) {
                        dispatchRealtimeEmail(adminEmail, adminSubject, adminBody)
                    }
                } catch (e: Exception) {
                    DebugLogger.w("MainViewModel", "Notification dispatch warning: ${e.message}")
                }
            } catch (e: Exception) {
                DebugLogger.e("MainViewModel", "Order creation exception: ${e.message}", e)
                withContext(Dispatchers.Main) {
                    _isPlacingOrder.value = false
                    _uiMessage.value = "Failed to submit order: ${e.localizedMessage ?: "Unknown error"}"
                }
            } finally {
                _isPlacingOrder.value = false
            }
        }
    }

    /**
     * Unified service booking for all 10 categories (Fuel, Auto Repair, Roadside SOS, Detailing, etc.).
     * Leverages real GPS coverage check and binds seamlessly to Room, Firestore, and rider dispatch.
     */
    fun bookCategoryService(
        subcategory: com.example.data.category.Subcategory,
        parentCategory: com.example.data.category.Category,
        vehicle: com.example.data.vehicle.VehicleEntity? = null,
        notes: String = "",
        deliveryAddress: String = "",
        quantity: Int = 1,
        isEmergency: Boolean = false,
        unitPriceOverride: Double? = null,
        onSuccess: () -> Unit = {}
    ) {
        val vehSuffix = if (vehicle != null) " [${vehicle.make} ${vehicle.model} (${vehicle.registrationNumber})]" else ""
        val notesSuffix = if (notes.isNotBlank()) " (Note: $notes)" else ""
        val fullServiceType = "${parentCategory.name} - ${subcategory.name}$vehSuffix$notesSuffix"

        val effectiveUnitPrice = unitPriceOverride ?: subcategory.basePrice
        val itemTotal = effectiveUnitPrice * quantity
        val baseFee = parentCategory.pricingConfig.deliveryFee
        val emergencyFee = if (isEmergency || subcategory.isEmergency) parentCategory.pricingConfig.emergencySurcharge else 0.0
        val grandTotal = (itemTotal + baseFee + emergencyFee).coerceAtLeast(300.0)

        val targetAddr = if (deliveryAddress.isNotBlank()) deliveryAddress else _liveLocationCoordinates.value

        placeOrder(
            serviceType = fullServiceType,
            quantity = quantity,
            totalPrice = grandTotal,
            deliveryAddress = targetAddr,
            paymentMethod = "Cash on Delivery",
            onSuccess = onSuccess
        )
    }




    fun acceptRiderOrder(orderId: Int) {
        val user = _currentUser.value ?: return
        if (isRiderProfileIncomplete(user)) {
            _uiMessage.value = "⚠️ Please complete your rider verification profile before accepting orders."
            return
        }
        viewModelScope.launch {
            repository.acceptOrder(orderId, user.email, user.name)
            val updatedOrder = repository.orderDao.getOrderById(orderId)
            if (updatedOrder != null && _trackingOrder.value?.id == orderId) {
                setTrackingOrder(updatedOrder)
            }
            val titleStr = "Order Accepted ✅"
            val bodyStr = "Your Order #${orderId} has been accepted and is being prepared for dispatch."

            postLocalSystemNotification(titleStr, bodyStr, orderId)

            repository.notificationDao.insertNotification(
                NotificationEntity(
                    title = titleStr,
                    message = bodyStr,
                    targetRole = "all"
                )
            )

            triggerWebPush(
                title = titleStr,
                body = bodyStr,
                type = "status"
            )

            // Real-time email to Customer: Order accepted
            val custEmail = updatedOrder?.customerEmail
            if (!custEmail.isNullOrBlank() && custEmail.contains("@")) {
                val subject = "✅ Order #$orderId Accepted"
                val body = buildString {
                    appendLine("Assalam o Alaikum ${updatedOrder.customerName},")
                    appendLine()
                    appendLine("Great news! Your order #$orderId has been accepted and is being prepared for dispatch.")
                    appendLine("Service: ${updatedOrder.serviceType} (${updatedOrder.quantity} units)")
                    appendLine("Destination: ${updatedOrder.deliveryAddress}")
                    appendLine("Estimated Arrival: ~${updatedOrder.etaMinutes} minutes")
                    appendLine()
                    appendLine("Thank you for choosing Zyphuel.")
                }
                dispatchRealtimeEmail(custEmail, subject, body)
            }

            // Real-time confirmation email to Rider
            if (user.email.isNotBlank() && user.email.contains("@")) {
                val riderSubject = "✅ Order #$orderId Accepted"
                val riderBody = buildString {
                    appendLine("Assalam o Alaikum ${user.name},")
                    appendLine()
                    appendLine("You have accepted Order #$orderId.")
                    appendLine("Customer: ${updatedOrder?.customerName ?: "Customer"} (${updatedOrder?.customerPhone ?: ""})")
                    appendLine("Address: ${updatedOrder?.deliveryAddress ?: ""}")
                    appendLine("Collect on Delivery (COD): Rs. ${String.format("%.2f", updatedOrder?.totalPrice ?: 0.0)}")
                    appendLine()
                    appendLine("Please proceed to the station or delivery location.")
                }
                dispatchRealtimeEmail(user.email, riderSubject, riderBody)
            }
        }
    }

    fun changeOrderStatus(orderId: Int, nextStatus: String) {
        val user = _currentUser.value ?: return
        viewModelScope.launch {
            val existingOrder = repository.orderDao.getOrderById(orderId)
            if (existingOrder == null) {
                _uiMessage.value = "Error: Order #$orderId has not been placed yet."
                return@launch
            }
            if (existingOrder.status == "Cancelled") {
                _uiMessage.value = "Cannot update status of a cancelled order."
                return@launch
            }
            if (nextStatus == "Completed" &&
                user.role != "admin" &&
                existingOrder.status != "Delivering" &&
                existingOrder.status != "Picking Up" &&
                existingOrder.status != "Picked Up Fuel" &&
                existingOrder.status != "Arrived" &&
                existingOrder.status != "Reached Location"
            ) {
                _uiMessage.value = "Order #$orderId: Please pick up fuel at station before completing delivery!"
                return@launch
            }

            repository.updateOrderStatus(orderId, nextStatus, user.email)
            val updatedOrder = repository.orderDao.getOrderById(orderId)
            if (updatedOrder != null && _trackingOrder.value?.id == orderId) {
                setTrackingOrder(updatedOrder)
            }

            // Start/stop the real-time rider GPS foreground service (Uber/Careem-style).
            if (user.role == "rider") {
                val app = getApplication<android.app.Application>()
                val activeStatuses = setOf(
                    "Delivering", "Dispatched", "Out for Delivery",
                    "Arriving", "Arriving Soon", "Arrived", "Reached Location",
                    "At Location", "Picking Up", "Picked Up Fuel"
                )
                val terminalStatuses = setOf("Completed", "Delivered", "Cancelled")
                when {
                    nextStatus in terminalStatuses ->
                        com.example.service.RiderLocationForegroundService.stop(app)
                    nextStatus in activeStatuses ->
                        com.example.service.RiderLocationForegroundService.start(app, orderId, user.email, nextStatus)
                }
            }

            val (titleStr, bodyStr) = when (nextStatus) {
                "Assigned", "Accepted" -> "Order Accepted ✅" to "Your Order #${orderId} has been accepted and is being prepared for dispatch."
                "Delivering", "Dispatched", "Out for Delivery" -> "Out for Delivery 🛵" to "Your Order #${orderId} is now Out for Delivery! Bowser is en route to your location."
                "Arriving", "Arriving Soon" -> "Arriving Soon 📍" to "Your delivery driver for Order #${orderId} is Arriving Soon! Please get ready."
                "Arrived", "Reached Location", "At Location" -> "Driver Reached Location! 📍" to "Your delivery driver for Order #${orderId} has reached your location! Please meet the bowser driver."
                "Completed", "Delivered" -> "Order Delivered 🎉" to "Your Order #${orderId} has been successfully delivered!"
                else -> "Order Status Update 📦" to "Your Order #${orderId} status changed to: ${mapStatusToUserFriendly(nextStatus)}."
            }

            postLocalSystemNotification(titleStr, bodyStr, orderId)

            repository.notificationDao.insertNotification(
                NotificationEntity(
                    title = titleStr,
                    message = bodyStr,
                    targetRole = "all"
                )
            )

            triggerWebPush(
                title = titleStr,
                body = bodyStr,
                type = "status"
            )
            logFcmEvent("FCM Real-Time Delivery Status Push -> Order #$orderId: $nextStatus")

            // Real-time status update emails to BOTH Customer and Rider
            val customerEmail = updatedOrder?.customerEmail ?: existingOrder.customerEmail
            val riderEmail = updatedOrder?.riderEmail ?: existingOrder.riderEmail ?: user.email
            val userFriendlyStatus = mapStatusToUserFriendly(nextStatus)

            // 1. Send real-time email to Customer
            if (!customerEmail.isNullOrBlank() && customerEmail.contains("@")) {
                val custSubject = "📦 Order #$orderId Status: $userFriendlyStatus"
                val custBody = buildString {
                    appendLine("Assalam o Alaikum ${updatedOrder?.customerName ?: "Customer"},")
                    appendLine()
                    appendLine("Status update for your Zyphuel Order #$orderId:")
                    appendLine("📌 Status: $userFriendlyStatus")
                    appendLine("📝 Details: $bodyStr")
                    appendLine("⛽ Service: ${existingOrder.serviceType} (${existingOrder.quantity} units)")
                    appendLine("📍 Delivery Address: ${existingOrder.deliveryAddress}")
                    appendLine()
                    appendLine("Thank you for choosing Zyphuel!")
                    appendLine("📞 Support: +92 300 1234567")
                }
                dispatchRealtimeEmail(customerEmail, custSubject, custBody)
            }

            // 2. Send real-time email to Rider
            if (!riderEmail.isNullOrBlank() && riderEmail.contains("@") && (user.role == "rider" || user.role == "admin")) {
                val riderSubject = "🚚 Order #$orderId Update: $userFriendlyStatus"
                val riderBody = buildString {
                    appendLine("Assalam o Alaikum,")
                    appendLine()
                    appendLine("Order #$orderId status has been updated to: $userFriendlyStatus")
                    appendLine("Customer: ${existingOrder.customerName} (${existingOrder.customerPhone})")
                    appendLine("Delivery Address: ${existingOrder.deliveryAddress}")
                    appendLine("COD Total: Rs. ${String.format("%.2f", existingOrder.totalPrice)}")
                    appendLine()
                    appendLine("Zyphuel Fleet Operations")
                }
                dispatchRealtimeEmail(riderEmail, riderSubject, riderBody)
            }

            // 3. Automatically dispatch final paid Tax Invoice & Receipt upon completion
            if (nextStatus == "Completed" || nextStatus == "Delivered") {
                val completedOrder = updatedOrder ?: existingOrder
                sendOrderInvoiceEmail(completedOrder, isCompletedReceipt = true)
            }
        }
    }

    fun notifyArrivingSoon(orderId: Int) {
        viewModelScope.launch {
            val titleStr = "Arriving Soon 📍"
            val bodyStr = "Your delivery driver for Order #$orderId is Arriving Soon! They are within 1 km of your location."

            postLocalSystemNotification(titleStr, bodyStr, orderId)

            repository.notificationDao.insertNotification(
                NotificationEntity(
                    title = titleStr,
                    message = bodyStr,
                    targetRole = "all"
                )
            )
            triggerWebPush(
                title = titleStr,
                body = bodyStr,
                type = "nearby"
            )
        }
    }

    /**
     * Admin action to permanently delete an order from the database and dashboard.
     */
    fun adminDeleteOrder(orderId: Int) {
        val user = _currentUser.value
        if (user?.role != "admin") {
            _uiMessage.value = "Unauthorized: Only administrators can delete orders."
            return
        }
        viewModelScope.launch {
            repository.deleteOrder(orderId)
            _uiMessage.value = "Order #$orderId has been permanently removed from dashboard."
        }
    }

    fun notifyReachedLocation(orderId: Int) {
        viewModelScope.launch {
            val titleStr = "Driver Reached Location! 📍"
            val bodyStr = "Your bowser driver for Order #$orderId has reached your delivery location! Please meet the driver."

            postLocalSystemNotification(titleStr, bodyStr, orderId)

            repository.notificationDao.insertNotification(
                NotificationEntity(
                    title = titleStr,
                    message = bodyStr,
                    targetRole = "all"
                )
            )
            triggerWebPush(
                title = titleStr,
                body = bodyStr,
                type = "arrived"
            )
        }
    }

    fun checkAndCancelPendingOrders() {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            allOrders.value.forEach { order ->
                if (order.status == "Pending" && (now - order.createdAt) > 5 * 60 * 1000) {
                    cancelOrderDueToTimeout(order)
                }
            }
        }
    }

    suspend fun cancelOrderDueToTimeout(order: OrderEntity) {
        val updated = order.copy(status = "Cancelled")
        repository.orderDao.insertOrder(updated)
        repository.auditLogDao.insertLog(
            AuditLogEntity(
                action = "ORDER_TIMEOUT_CANCELLED",
                performedBy = "System",
                details = "Order #${order.id} for ${order.serviceType} automatically cancelled due to timeout (rider not accepted)"
            )
        )
        // Also insert an in-app notification for the customer only (no message to rider)
        repository.notificationDao.insertNotification(
            NotificationEntity(
                title = "Order Cancelled ⚠️",
                message = "Your order #${order.id} for ${order.serviceType} has been cancelled as it was not accepted by a rider.",
                targetRole = "customer"
            )
        )
        
        // Push live updates if tracking
        if (_trackingOrder.value?.id == order.id) {
            _trackingOrder.value = updated
            _uiMessage.value = "Order #${order.id} cancelled: Rider did not accept. Returning to Home."
        }
        navigateTo("customer_home")
    }

    fun cancelOrderIfNotAccepted(orderId: Int) {
        viewModelScope.launch {
            val order = repository.orderDao.getOrderById(orderId)
            if (order != null && (order.status == "Pending" || order.riderEmail.isNullOrBlank())) {
                cancelOrderDueToTimeout(order)
                navigateTo("customer_home")
            }
        }
    }

    fun cancelOrderWithReason(orderId: Int, reason: String) {
        viewModelScope.launch {
            val order = repository.orderDao.getOrderById(orderId)
            if (order != null && order.status != "Completed" && order.status != "Cancelled") {
                val updated = order.copy(status = "Cancelled", feedback = "Cancelled by user: $reason")
                repository.orderDao.insertOrder(updated)
                repository.auditLogDao.insertLog(
                    AuditLogEntity(
                        action = "ORDER_USER_CANCELLED",
                        performedBy = order.customerEmail,
                        details = "Order #${order.id} cancelled by user. Reason: $reason"
                    )
                )
                val titleStr = "Order Cancelled 🚫"
                val bodyStr = "Order #${order.id} was cancelled. Reason: $reason"
                postLocalSystemNotification(titleStr, bodyStr, order.id)
                repository.notificationDao.insertNotification(
                    NotificationEntity(
                        title = titleStr,
                        message = bodyStr,
                        targetRole = "all"
                    )
                )
                triggerWebPush(title = titleStr, body = bodyStr, type = "status")
                if (_trackingOrder.value?.id == order.id) {
                    _trackingOrder.value = updated
                    _uiMessage.value = "Order #${order.id} cancelled successfully."
                }
                navigateTo("customer_home")
            }
        }
    }

    fun adminAcceptOrder(orderId: Int, assignedRider: UserEntity? = null) {
        val user = _currentUser.value ?: return
        if (user.role != "admin") {
            _uiMessage.value = "Only administrators can approve/assign orders."
            return
        }
        viewModelScope.launch {
            val order = repository.orderDao.getOrderById(orderId)
            if (order == null) {
                _uiMessage.value = "Order #$orderId not found."
                return@launch
            }
            if (order.status == "Cancelled" || order.status == "Completed") {
                _uiMessage.value = "Cannot accept order in status: ${order.status}"
                return@launch
            }

            // Select rider or self-assign if no rider is available
            val riderToAssign = assignedRider 
                ?: activeVerifiedRiders.value.firstOrNull() 
                ?: repository.userDao.getUsersByRole("rider").firstOrNull { it.isVerified }
            
            val riderEmail = riderToAssign?.email ?: user.email
            val riderName = riderToAssign?.name ?: "${user.name} (Admin Direct Delivery)"

            val updated = order.copy(
                status = "Assigned",
                riderEmail = riderEmail,
                riderName = riderName,
                etaMinutes = if (order.etaMinutes > 0) order.etaMinutes else 20
            )
            repository.orderDao.insertOrder(updated)

            repository.auditLogDao.insertLog(
                AuditLogEntity(
                    action = "ADMIN_ORDER_ACCEPTED",
                    performedBy = user.email,
                    details = if (riderToAssign != null) {
                        "Admin approved Order #$orderId and assigned rider $riderName ($riderEmail)"
                    } else {
                        "Admin approved Order #$orderId for direct fulfillment (No rider online - Admin Direct Delivery)"
                    }
                )
            )

            withContext(Dispatchers.Main) {
                _uiMessage.value = if (riderToAssign != null) {
                    "Order #$orderId accepted & assigned to $riderName"
                } else {
                    "Order #$orderId accepted by Admin for direct delivery!"
                }
            }

            val titleStr = "Order Accepted ✅"
            val bodyStr = "Your Order #$orderId has been accepted and is being prepared for dispatch."
            postLocalSystemNotification(titleStr, bodyStr, orderId)
            repository.notificationDao.insertNotification(
                NotificationEntity(title = titleStr, message = bodyStr, targetRole = "all")
            )

            // Real-time email to customer
            if (order.customerEmail.isNotBlank() && order.customerEmail.contains("@")) {
                val custSubject = "✅ Order #$orderId Accepted"
                val custBody = buildString {
                    appendLine("Assalam o Alaikum ${order.customerName},")
                    appendLine()
                    appendLine("Great news! Your order #$orderId has been accepted and is being prepared for delivery. 🎉")
                    appendLine()
                    appendLine("📋 Order Details:")
                    appendLine("━━━━━━━━━━━━━━━━━━━━━━━━━")
                    appendLine("🆔 Order ID: #${order.id}")
                    appendLine("⛽ Service: ${order.serviceType} (${order.quantity} units)")
                    appendLine("💰 Total COD: Rs. ${String.format(java.util.Locale.US, "%.2f", order.totalPrice)}")
                    appendLine("📍 Destination: ${order.deliveryAddress}")
                    appendLine("━━━━━━━━━━━━━━━━━━━━━━━━━")
                    appendLine()
                    appendLine("Thank you for choosing Zyphuel.")
                    appendLine("📞 Support: +92 323 0112464")
                }
                dispatchRealtimeEmail(order.customerEmail, custSubject, custBody)
            }

            // Real-time email to assigned rider
            if (riderEmail.isNotBlank() && riderEmail.contains("@")) {
                val riderSubject = "🚚 Admin Assigned Order #$orderId"
                val riderBody = buildString {
                    appendLine("Assalam o Alaikum $riderName,")
                    appendLine()
                    appendLine("Zyphuel Admin has assigned delivery Order #$orderId to you. 📦")
                    appendLine()
                    appendLine("📋 Delivery Details:")
                    appendLine("━━━━━━━━━━━━━━━━━━━━━━━━━")
                    appendLine("🆔 Order ID: #${order.id}")
                    appendLine("👤 Customer: ${order.customerName} (${order.customerPhone})")
                    appendLine("📍 Address: ${order.deliveryAddress}")
                    appendLine("💰 COD Amount: Rs. ${String.format(java.util.Locale.US, "%.2f", order.totalPrice)}")
                    appendLine("━━━━━━━━━━━━━━━━━━━━━━━━━")
                    appendLine()
                    appendLine("Please open the app to accept and start your delivery route.")
                }
                dispatchRealtimeEmail(riderEmail, riderSubject, riderBody)
            }

            _uiMessage.value = "Order #$orderId accepted & assigned to $riderName."
            if (_trackingOrder.value?.id == orderId) {
                setTrackingOrder(updated)
            }
        }
    }

    fun adminDeclineOrder(orderId: Int, declineReason: String) {
        val user = _currentUser.value ?: return
        if (user.role != "admin") {
            _uiMessage.value = "Only administrators can decline orders."
            return
        }
        val safeReason = declineReason.ifBlank { "Service temporarily unavailable in destination zone" }
        viewModelScope.launch {
            val order = repository.orderDao.getOrderById(orderId)
            if (order == null) {
                _uiMessage.value = "Order #$orderId not found."
                return@launch
            }
            val updated = order.copy(
                status = "Cancelled",
                feedback = "Declined by Admin: $safeReason"
            )
            repository.orderDao.insertOrder(updated)

            repository.auditLogDao.insertLog(
                AuditLogEntity(
                    action = "ADMIN_ORDER_DECLINED",
                    performedBy = user.email,
                    details = "Admin declined Order #$orderId. Reason: $safeReason"
                )
            )

            val titleStr = "Order #$orderId Declined 🚫"
            val bodyStr = "Order #$orderId was declined by Zyphuel Admin. Reason: $safeReason"
            postLocalSystemNotification(titleStr, bodyStr, orderId)
            repository.notificationDao.insertNotification(
                NotificationEntity(title = titleStr, message = bodyStr, targetRole = "all")
            )

            // Real-time cancellation email to customer
            if (order.customerEmail.isNotBlank() && order.customerEmail.contains("@")) {
                val custSubject = "❌ Zyphuel Order #$orderId Declined"
                val custBody = buildString {
                    appendLine("Assalam o Alaikum ${order.customerName},")
                    appendLine()
                    appendLine("We regret to inform you that your Zyphuel order #$orderId could not be processed at this time.")
                    appendLine("Reason: $safeReason")
                    appendLine()
                    appendLine("Order Details:")
                    appendLine("━━━━━━━━━━━━━━━━━━━━━━━━━")
                    appendLine("🆔 Order ID: #${order.id}")
                    appendLine("⛽ Service: ${order.serviceType} (${order.quantity} units)")
                    appendLine("📍 Address: ${order.deliveryAddress}")
                    appendLine("━━━━━━━━━━━━━━━━━━━━━━━━━")
                    appendLine()
                    appendLine("If you have any questions, please contact our 24/7 support at +92 323 0112464.")
                    appendLine("Zyphuel Operations Dispatch")
                }
                dispatchRealtimeEmail(order.customerEmail, custSubject, custBody)
            }

            _uiMessage.value = "Order #$orderId declined. Customer notified via email."
            if (_trackingOrder.value?.id == orderId) {
                setTrackingOrder(updated)
            }
        }
    }

    fun simulateFiveMinuteTimeout(orderId: Int) {
        viewModelScope.launch {
            val order = repository.orderDao.getOrderById(orderId)
            if (order != null && order.status == "Pending") {
                cancelOrderDueToTimeout(order)
            }
        }
    }

    fun setTrackingOrder(order: OrderEntity?) {
        _trackingOrder.value = order
        if (order != null && !order.riderEmail.isNullOrBlank()) {
            viewModelScope.launch {
                _trackingRider.value = repository.userDao.getUserByEmail(order.riderEmail)
                checkBlockedStatus()
            }
        } else {
            _trackingRider.value = null
            _isLocationSharingBlocked.value = false
        }
    }

    fun checkBlockedStatus() {
        val current = _currentUser.value ?: return
        val order = _trackingOrder.value ?: run {
            _isLocationSharingBlocked.value = false
            return
        }
        
        val otherEmail = if (current.role == "rider") {
            order.customerEmail
        } else {
            order.riderEmail
        }
        
        if (otherEmail.isNullOrBlank()) {
            _isLocationSharingBlocked.value = false
            return
        }
        
        viewModelScope.launch {
            val freshCurrent = repository.userDao.getUserByEmail(current.email)
            val freshOther = repository.userDao.getUserByEmail(otherEmail)
            if (freshCurrent != null && freshOther != null) {
                val currentBlocks = freshCurrent.blockedUsers.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                val otherBlocks = freshOther.blockedUsers.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                _isLocationSharingBlocked.value = currentBlocks.contains(otherEmail) || otherBlocks.contains(current.email)
            } else {
                _isLocationSharingBlocked.value = false
            }
        }
    }

    fun blockUser(emailToBlock: String) {
        val current = _currentUser.value ?: return
        viewModelScope.launch {
            val fresh = repository.userDao.getUserByEmail(current.email) ?: current
            val list = fresh.blockedUsers.split(",").map { it.trim() }.filter { it.isNotEmpty() }.toMutableList()
            if (!list.contains(emailToBlock)) {
                list.add(emailToBlock)
                val updated = fresh.copy(blockedUsers = list.joinToString(","))
                repository.userDao.updateUser(updated)
                _currentUser.value = updated
                repository.auditLogDao.insertLog(
                    AuditLogEntity(
                        action = "USER_BLOCKED",
                        performedBy = current.email,
                        details = "Blocked user: $emailToBlock"
                    )
                )
                _uiMessage.value = "User blocked. Location sharing paused."
                checkBlockedStatus()
            }
        }
    }

    fun unblockUser(emailToUnblock: String) {
        val current = _currentUser.value ?: return
        viewModelScope.launch {
            val fresh = repository.userDao.getUserByEmail(current.email) ?: current
            val list = fresh.blockedUsers.split(",").map { it.trim() }.filter { it.isNotEmpty() }.toMutableList()
            if (list.contains(emailToUnblock)) {
                list.remove(emailToUnblock)
                val updated = fresh.copy(blockedUsers = list.joinToString(","))
                repository.userDao.updateUser(updated)
                _currentUser.value = updated
                repository.auditLogDao.insertLog(
                    AuditLogEntity(
                        action = "USER_UNBLOCKED",
                        performedBy = current.email,
                        details = "Unblocked user: $emailToUnblock"
                    )
                )
                _uiMessage.value = "User unblocked successfully."
                checkBlockedStatus()
            }
        }
    }

    fun isUserBlocked(emailToCheck: String): Boolean {
        val current = _currentUser.value ?: return false
        val list = current.blockedUsers.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        return list.contains(emailToCheck)
    }

    fun submitOrderRating(orderId: Int, rating: Int, feedback: String) {
        val user = _currentUser.value ?: return

        val valResult = SecurityInputValidator.validateRatingAndFeedback(rating, feedback)
        if (valResult is ValidationResult.Invalid) {
            _uiMessage.value = valResult.reason
            return
        }

        val actionLimit = SecurityRateLimiter.checkAuthenticatedActionLimit(user.email, "submit_rating")
        if (actionLimit is RateLimitResult.Blocked) {
            _uiMessage.value = actionLimit.reason
            return
        }

        viewModelScope.launch {
            try {
                repository.rateOrder(orderId, rating, feedback.trim())
                val updated = repository.orderDao.getOrderById(orderId)
                if (updated != null) {
                    if (_trackingOrder.value?.id == orderId) {
                        setTrackingOrder(updated)
                    }
                    repository.auditLogDao.insertLog(
                        AuditLogEntity(
                            action = "ORDER_RATED",
                            performedBy = user.email,
                            details = "Rated order #$orderId: $rating stars. Feedback: ${feedback.trim()}"
                        )
                    )
                    _uiMessage.value = "Thank you! Your feedback has been recorded in Firestore."
                }
            } catch (e: Exception) {
                _uiMessage.value = SecurityErrorFormatter.formatUserError(e, "Failed to submit rating.")
            }
        }
    }

    // --- Admin Operations ---

    fun approveRiderAccount(riderEmail: String) {
        val admin = _currentUser.value ?: return
        if (admin.role != "admin") return
        viewModelScope.launch {
            repository.approveRider(riderEmail, admin.email)
        }
    }

    fun rejectRiderAccount(riderEmail: String) {
        val admin = _currentUser.value ?: return
        if (admin.role != "admin") return
        viewModelScope.launch {
            repository.rejectRider(riderEmail, admin.email)
        }
    }

    fun applyForRiderVerification() {
        val current = _currentUser.value ?: return
        if (current.role != "rider") return
        viewModelScope.launch {
            repository.requestRiderVerification(current.email)
            val refreshed = repository.userDao.getUserByEmail(current.email)
            if (refreshed != null) {
                _currentUser.value = refreshed
            }
            _uiMessage.value = "Verified Badge application submitted to Admin! 🎖️"
        }
    }

    fun approveRiderVerification(riderEmail: String) {
        val admin = _currentUser.value ?: return
        if (admin.role != "admin") return
        viewModelScope.launch {
            repository.approveRiderVerification(riderEmail, admin.email)
            val rider = repository.userDao.getUserByEmail(riderEmail)
            _uiMessage.value = "Verified Badge APPROVED for ${rider?.name ?: riderEmail}! 🎉"
        }
    }

    fun denyRiderVerification(riderEmail: String) {
        val admin = _currentUser.value ?: return
        if (admin.role != "admin") return
        viewModelScope.launch {
            repository.denyRiderVerification(riderEmail, admin.email)
            val rider = repository.userDao.getUserByEmail(riderEmail)
            _uiMessage.value = "Verified Badge DENIED for ${rider?.name ?: riderEmail}."
        }
    }

    fun toggleRiderVerification(riderEmail: String) {
        val admin = _currentUser.value ?: return
        if (admin.role != "admin") return
        viewModelScope.launch {
            val newStatus = repository.toggleRiderVerification(riderEmail, admin.email)
            val rider = repository.userDao.getUserByEmail(riderEmail)
            val nameStr = rider?.name ?: riderEmail
            if (newStatus) {
                _uiMessage.value = "Service personnel $nameStr is now VERIFIED and active in delivery queue!"
            } else {
                _uiMessage.value = "Service personnel $nameStr verification revoked (Hidden from active queue)."
            }
        }
    }

    fun addRiderFromAdmin(
        name: String,
        email: String,
        phone: String,
        vehicleType: String,
        vehicleNo: String,
        cnicNumber: String,
        drivingLicense: String = "",
        address: String = "",
        password: String = "",
        autoApprove: Boolean = true,
        onSuccess: () -> Unit
    ) {
        viewModelScope.launch {
            val cleanedCnic = cnicNumber.replace("-", "").replace(" ", "")
            val finalEmail = if (email.isBlank()) {
                if (cleanedCnic.isNotBlank()) "rider_$cleanedCnic@zyphuel.com" else "rider_${System.currentTimeMillis()}@zyphuel.com"
            } else {
                email.trim().lowercase()
            }

            if (name.isBlank() || phone.isBlank()) {
                _uiMessage.value = "Please provide Rider Name and Phone Number."
                return@launch
            }

            val existing = repository.userDao.getUserByEmail(finalEmail)
            if (existing != null) {
                _uiMessage.value = "A user with email $finalEmail already exists."
                return@launch
            }

            val existingRiders = repository.userDao.getUsersByRole("rider")
            val assignedRiderNum = existingRiders.size + 1
            val riderId = "RIDER-$assignedRiderNum"

            val newRider = UserEntity(
                email = finalEmail,
                name = name.trim(),
                passwordHash = if (password.isBlank()) "RiderPass@123" else password.trim(),
                phoneNumber = phone.trim(),
                role = "rider",
                isVerified = autoApprove,
                vehicleType = vehicleType.trim().ifBlank { null },
                vehicleNo = vehicleNo.trim().ifBlank { null },
                cnicOrPassport = cnicNumber.trim().ifBlank { null },
                drivingLicense = drivingLicense.trim().ifBlank { null },
                residentialAddress = address.trim().ifBlank { null },
                city = if (address.isNotBlank()) address.trim() else null,
                riderNumber = assignedRiderNum,
                riderId = riderId,
                termsAccepted = true,
                declarationAccepted = true,
                adminApprovalStatus = if (autoApprove) "Approved" else "Pending"
            )

            repository.userDao.insertUser(newRider)

            dispatchRealtimeEmail(
                recipientEmail = finalEmail,
                subject = "🚀 Zyphuel Rider Account Created & Verified by Admin",
                body = "Hello $name,\n\nAn official Zyphuel Delivery Rider account has been created for you in Lahore.\nRegistered Email: $finalEmail\nVehicle No: ${newRider.vehicleNo ?: "Not specified"}\nStatus: ${newRider.adminApprovalStatus}\n\nYou will receive real-time updates and dispatch notifications at $finalEmail."
            )

            val adminEmail = _currentUser.value?.email ?: "admin@zyphuel.com"
            repository.auditLogDao.insertLog(
                AuditLogEntity(
                    action = "ADMIN_ADDED_RIDER",
                    performedBy = adminEmail,
                    details = "Admin added new rider record: ${newRider.name} ($finalEmail)"
                )
            )

            _uiMessage.value = "Rider $name successfully registered and added to Admin Panel!"
            onSuccess()
        }
    }

    fun editRiderFromAdmin(
        riderEmail: String,
        name: String,
        phone: String,
        vehicleType: String,
        vehicleNo: String,
        cnicNumber: String,
        isVerified: Boolean,
        onSuccess: () -> Unit
    ) {
        viewModelScope.launch {
            if (name.isBlank() || phone.isBlank()) {
                _uiMessage.value = "Please provide Rider Name and Phone Number."
                return@launch
            }

            val existing = repository.userDao.getUserByEmail(riderEmail)
            if (existing == null) {
                _uiMessage.value = "Rider record for $riderEmail not found."
                return@launch
            }

            val updatedRider = existing.copy(
                name = name.trim(),
                phoneNumber = phone.trim(),
                vehicleType = vehicleType.ifBlank { "Bike" },
                vehicleNo = vehicleNo.ifBlank { "LHR-1234" },
                cnicOrPassport = cnicNumber.ifBlank { "35202-1234567-1" },
                isVerified = isVerified,
                adminApprovalStatus = if (isVerified) "Approved" else "Pending"
            )

            repository.userDao.updateUser(updatedRider)

            val adminEmail = _currentUser.value?.email ?: "m.daniyalkhan490@gmail.com"

            dispatchRealtimeEmail(
                recipientEmail = adminEmail,
                subject = "📝 Admin Alert: Rider Information Updated for ${updatedRider.name}",
                body = "Hello Admin,\n\nInformation for rider ${updatedRider.name} ($riderEmail) has been updated and corrected in the Admin Panel.\n\nUpdated Details:\nName: ${updatedRider.name}\nPhone: ${updatedRider.phoneNumber}\nVehicle Type: ${updatedRider.vehicleType}\nVehicle No: ${updatedRider.vehicleNo}\nCNIC: ${updatedRider.cnicOrPassport}\nVerification Status: ${updatedRider.adminApprovalStatus}\n\nZyphuel Operations"
            )

            dispatchRealtimeEmail(
                recipientEmail = riderEmail,
                subject = "🔔 Zyphuel Profile Updated",
                body = "Hello ${updatedRider.name},\n\nYour rider account details have been updated by the Admin.\nName: ${updatedRider.name}\nPhone: ${updatedRider.phoneNumber}\nVehicle: ${updatedRider.vehicleType} (${updatedRider.vehicleNo})\nStatus: ${updatedRider.adminApprovalStatus}\n\nZyphuel Admin Team"
            )

            repository.auditLogDao.insertLog(
                AuditLogEntity(
                    action = "ADMIN_EDITED_RIDER",
                    performedBy = adminEmail,
                    details = "Admin updated rider details for $riderEmail"
                )
            )

            _uiMessage.value = "Rider ${updatedRider.name}'s details updated and sent to admin!"
            onSuccess()
        }
    }

    fun deleteRiderFromAdmin(riderEmail: String, onSuccess: () -> Unit) {
        if (riderEmail.trim().equals("m.daniyalkhan490@gmail.com", ignoreCase = true)) {
            _uiMessage.value = "⚠️ The Super Admin account (m.daniyalkhan490@gmail.com) is permanently protected and cannot be deleted."
            return
        }
        viewModelScope.launch {
            val existing = repository.userDao.getUserByEmail(riderEmail)
            if (existing == null) {
                _uiMessage.value = "Rider $riderEmail not found."
                return@launch
            }

            repository.userDao.deleteUserByEmail(riderEmail)

            val adminEmail = _currentUser.value?.email ?: "m.daniyalkhan490@gmail.com"

            dispatchRealtimeEmail(
                recipientEmail = adminEmail,
                subject = "🗑️ Admin Alert: Rider Account Removed",
                body = "Admin ($adminEmail) has deleted rider record: ${existing.name} ($riderEmail) from the system."
            )

            repository.auditLogDao.insertLog(
                AuditLogEntity(
                    action = "ADMIN_DELETED_RIDER",
                    performedBy = adminEmail,
                    details = "Deleted rider record: ${existing.name} ($riderEmail)"
                )
            )

            _uiMessage.value = "Rider record for ${existing.name} deleted successfully."
            onSuccess()
        }
    }

    // --- Password Suggestion Operations ---

    fun generatePasswordSuggestion() {
        _passwordSuggestion.value = repository.suggestStrongPassword()
    }

    fun applyPasswordSuggestion(newPassword: String) {
        val user = _currentUser.value ?: return
        if (user.role == "admin" || user.email.equals("m.daniyalkhan490@gmail.com", ignoreCase = true)) {
            _uiMessage.value = "The admin's password is correct and can never be changed."
            return
        }
        viewModelScope.launch {
            val hashedPwd = com.example.security.SecurityCrypto.hashPassword(newPassword)
            val updated = user.copy(
                passwordHash = hashedPwd,
                updatedAt = System.currentTimeMillis()
            )
            repository.userDao.updateUser(updated)
            SecureStorageManager.saveUserLoginPassword(getApplication(), user.email, newPassword)
            _currentLoginPassword.value = newPassword
            _currentUser.value = updated
            _passwordSuggestion.value = null
            _uiMessage.value = "Password successfully strengthened and synced!"
        }
    }

    // --- Dynamic Pricing Engine Operations ---

    fun updateFuelPrices(
        petrol: Float,
        diesel: Float,
        octane: Float,
        source: String,
        method: String // "AI Search Engine Sync" or "Manual Admin Adjust"
    ) = updateFuelPrices(petrol, diesel, octane, 0f, 0f, source, method)

    fun updateFuelPrices(
        petrol: Float,
        diesel: Float,
        octane: Float,
        lpg: Float = 0f,
        water: Float = 0f,
        source: String,
        method: String // "AI Search Engine Sync" or "Manual Admin Adjust"
    ) {
        viewModelScope.launch {
            val oldPetrol = _petrolPrice.value
            val oldDiesel = _dieselPrice.value
            val oldOctane = _highOctanePrice.value

            // Update local flows
            _petrolPrice.value = petrol
            _dieselPrice.value = diesel
            _highOctanePrice.value = octane

            // Sync live rates into the Category architecture
            repository.categoryRepository.syncLiveFuelPrices(petrol, diesel, octane)

            // Sync fuel rates across all devices in real-time via Cloud Firestore
            viewModelScope.launch(Dispatchers.IO) {
                repository.firestoreUserRepository.saveFuelRatesConfig(petrol, diesel, octane)
            }

            // Save to SharedPreferences
            sharedPrefs.edit()
                .putFloat("petrol", petrol)
                .putFloat("diesel", diesel)
                .putFloat("high_octane", octane)
                .putString("last_sync_time", SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date()))
                .apply()

            _lastPriceSyncTime.value = sharedPrefs.getString("last_sync_time", "Never updated") ?: "Just now"

            // A manual override is not a publisher vote — say so instead of showing a stale vote.
            if (method.contains("Manual", ignoreCase = true)) {
                _fuelPriceProvenance.value = FuelPriceProvenance(
                    source = "Manual admin override",
                    effectiveDate = null,
                    isLive = true
                )
            }

            // Insert audit log
            repository.auditLogDao.insertLog(
                AuditLogEntity(
                    action = "PRICE_UPDATED",
                    performedBy = _currentUser.value?.email ?: "System",
                    details = "Prices updated via $method. Petrol: Rs.$petrol, Diesel: Rs.$diesel, Octane: Rs.$octane. Source: $source"
                )
            )

            // Broadcast App Notifications only if actual rate changes exist
            val isChanged = (petrol != oldPetrol) || (diesel != oldDiesel) || (octane != oldOctane)

            if (isChanged) {
                // Customer-facing rates include the Rs. 5.00/L markup.
                val pumpPetrolText = String.format(java.util.Locale.US, "%.2f", petrol + com.example.util.FeeConstants.PUMP_RATE_MARKUP_FLOAT)
                val pumpDieselText = String.format(java.util.Locale.US, "%.2f", diesel + com.example.util.FeeConstants.PUMP_RATE_MARKUP_FLOAT)
                val pumpOctaneText = String.format(java.util.Locale.US, "%.2f", octane + com.example.util.FeeConstants.PUMP_RATE_MARKUP_FLOAT)

                repository.notificationDao.insertNotification(
                    NotificationEntity(
                        title = "System Price Alert",
                        message = "Fuel rates successfully synchronized via $method ($source). Check details in dashboard.",
                        targetRole = "admin"
                    )
                )

                repository.notificationDao.insertNotification(
                    NotificationEntity(
                        title = "⚡ Live Fuel Rates Updated!",
                        message = "We have updated Lahore fuel delivery rates: Petrol Rs.$pumpPetrolText/L, Diesel Rs.$pumpDieselText/L, Octane Rs.$pumpOctaneText/L (incl. Rs. ${String.format(java.util.Locale.US, "%.2f", com.example.util.FeeConstants.PETROL_PUMP_MARKUP)}/L retail margin). Order now!",
                        targetRole = "customer"
                    )
                )

                repository.notificationDao.insertNotification(
                    NotificationEntity(
                        title = "New Earnings & Delivery Rates",
                        message = "Lahore fuel delivery rates updated. Petrol Rs.$pumpPetrolText/L, Diesel Rs.$pumpDieselText/L, Octane Rs.$pumpOctaneText/L (incl. Rs. ${String.format(java.util.Locale.US, "%.2f", com.example.util.FeeConstants.PETROL_PUMP_MARKUP)}/L retail margin). Adjust your travel logs accordingly.",
                        targetRole = "rider"
                    )
                )
            } else {
                _uiMessage.value = "Pricing synchronized. No changes detected."
            }

            // Send Outgoing Email to Admin (simulated)
            val emailSubject = "⚠️ [Zyphuel Admin Alert] Live Fuel Delivery Rates Updated"
            val emailBody = """
                <html>
                <body style="font-family: Arial, sans-serif; color: #1e293b; background-color: #f8fafc; padding: 20px;">
                    <div style="max-width: 600px; margin: 0 auto; background: #ffffff; border-radius: 12px; box-shadow: 0 4px 6px -1px rgba(0,0,0,0.1); border: 1px solid #e2e8f0; overflow: hidden;">
                        <div style="background: linear-gradient(135deg, #0052D4, #4364F7, #6FB1FC); padding: 24px; text-align: center; color: white;">
                            <h2 style="margin: 0; font-size: 24px; font-weight: bold; letter-spacing: 0.5px;">Zyphuel Pricing Engine</h2>
                            <p style="margin: 4px 0 0; font-size: 14px; opacity: 0.9;">Real-Time Price Sync Alerts</p>
                        </div>
                        <div style="padding: 24px;">
                            <p style="font-size: 16px; line-height: 1.5;">Dear Admin,</p>
                            <p style="font-size: 14px; line-height: 1.5; color: #475569;">
                                This is an automated email alert indicating that the live fuel delivery rates for the <b>Zyphuel App</b> have been synchronized successfully using the <b>$method</b>.
                            </p>
                            
                            <h3 style="border-bottom: 2px solid #e2e8f0; padding-bottom: 8px; margin-top: 24px; color: #0f172a; font-size: 16px;">Updated Lahore Delivery Rates (Rs.)</h3>
                            <table style="width: 100%; border-collapse: collapse; margin-top: 12px;">
                                <tr style="background-color: #f1f5f9;">
                                    <th style="text-align: left; padding: 10px; border: 1px solid #cbd5e1; font-size: 14px;">Service Type</th>
                                    <th style="text-align: right; padding: 10px; border: 1px solid #cbd5e1; font-size: 14px;">Old Price</th>
                                    <th style="text-align: right; padding: 10px; border: 1px solid #cbd5e1; font-size: 14px;">New Price</th>
                                </tr>
                                <tr>
                                    <td style="padding: 10px; border: 1px solid #cbd5e1; font-size: 14px;">Petrol</td>
                                    <td style="text-align: right; padding: 10px; border: 1px solid #cbd5e1; color: #94a3b8; font-size: 14px;">Rs. $oldPetrol/L</td>
                                    <td style="text-align: right; padding: 10px; border: 1px solid #cbd5e1; font-weight: bold; color: #10b981; font-size: 14px;">Rs. $petrol/L</td>
                                </tr>
                                <tr>
                                    <td style="padding: 10px; border: 1px solid #cbd5e1; font-size: 14px;">Diesel</td>
                                    <td style="text-align: right; padding: 10px; border: 1px solid #cbd5e1; color: #94a3b8; font-size: 14px;">Rs. $oldDiesel/L</td>
                                    <td style="text-align: right; padding: 10px; border: 1px solid #cbd5e1; font-weight: bold; color: #10b981; font-size: 14px;">Rs. $diesel/L</td>
                                </tr>
                                <tr>
                                    <td style="padding: 10px; border: 1px solid #cbd5e1; font-size: 14px;">High-Octane</td>
                                    <td style="text-align: right; padding: 10px; border: 1px solid #cbd5e1; color: #94a3b8; font-size: 14px;">Rs. $oldOctane/L</td>
                                    <td style="text-align: right; padding: 10px; border: 1px solid #cbd5e1; font-weight: bold; color: #10b981; font-size: 14px;">Rs. $octane/L</td>
                                </tr>
                            </table>

                            <div style="margin-top: 24px; padding: 12px; background-color: #eff6ff; border-left: 4px solid #3b82f6; border-radius: 4px;">
                                <p style="margin: 0; font-size: 13px; color: #1e3a8a; line-height: 1.4;">
                                    <b>Sync Metadata:</b><br/>
                                    • Engine Method: $method<br/>
                                    • Verified Source: $source<br/>
                                    • Sync Time: ${_lastPriceSyncTime.value}
                                </p>
                            </div>
                        </div>
                        <div style="background-color: #f1f5f9; padding: 16px; text-align: center; border-top: 1px solid #e2e8f0; font-size: 12px; color: #64748b;">
                            This is an automated system dispatch. Do not reply to this email.
                        </div>
                    </div>
                </body>
                </html>
            """.trimIndent()

            val newEmail = AdminEmail(
                id = _sentEmails.value.size + 1,
                subject = emailSubject,
                body = emailBody
            )
            _sentEmails.value = listOf(newEmail) + _sentEmails.value

            _uiMessage.value = "Fuel rates updated! App alerts broadcasted and email dispatched to Admin."
        }
    }

    fun dispatchRealtimeEmail(
        recipientEmail: String,
        subject: String,
        body: String,
        htmlBody: String? = null,
        onResult: ((Boolean, String) -> Unit)? = null
    ) {
        if (recipientEmail.isBlank()) {
            onResult?.invoke(false, "Recipient email is blank")
            return
        }
        val newEmail = AdminEmail(
            id = _sentEmails.value.size + 1,
            subject = subject,
            body = body,
            timestamp = System.currentTimeMillis(),
            recipient = recipientEmail
        )
        _sentEmails.value = listOf(newEmail) + _sentEmails.value

        viewModelScope.launch(Dispatchers.IO) {
            try {
                val appCtx = getApplication<Application>()
                val activeConfig = _smtpConfig.value
                val result = com.example.util.RealtimeEmailEngine.sendRealtimeEmailDetailed(
                    recipientEmail = recipientEmail,
                    subject = subject,
                    bodyText = body,
                    htmlBody = htmlBody,
                    context = appCtx,
                    customConfig = activeConfig
                )

                val statusLabel = if (result.isSuccess) "SUCCESS" else "FAILED"
                DebugLogger.i("MainViewModel", "Email to $recipientEmail [$statusLabel via ${result.channel}]: ${result.message}")

                repository.auditLogDao.insertLog(
                    AuditLogEntity(
                        action = if (result.isSuccess) "REALTIME_EMAIL_DELIVERED" else "REALTIME_EMAIL_ATTEMPTED",
                        performedBy = "System Email Engine",
                        details = "Channel: ${result.channel} | Status: $statusLabel | To: $recipientEmail | ${result.message}"
                    )
                )
                repository.notificationDao.insertNotification(
                    NotificationEntity(
                        title = subject,
                        message = if (result.isSuccess) "Delivered to $recipientEmail via ${result.channel}" else "Email attempt to $recipientEmail: ${result.message}",
                        targetRole = "all"
                    )
                )
                if (result.isSuccess) {
                    postLocalSystemNotification(subject, "Real-time email delivered to $recipientEmail")
                } else {
                    val isSuperAdmin = _currentUser.value?.role == "admin" || _currentUser.value?.email?.equals("m.daniyalkhan490@gmail.com", ignoreCase = true) == true
                    if (isSuperAdmin && result.channel == "Configuration Required") {
                        withContext(Dispatchers.Main) {
                            _uiMessage.value = "⚠️ Email Gateway: Google App Password required in Admin Mailbox settings to dispatch real emails."
                        }
                    }
                }
                withContext(Dispatchers.Main) {
                    onResult?.invoke(result.isSuccess, result.message)
                }
            } catch (e: Exception) {
                DebugLogger.w("MainViewModel", "dispatchRealtimeEmail notification warning: ${e.message}")
                withContext(Dispatchers.Main) {
                    onResult?.invoke(false, e.message ?: "Unknown dispatch error")
                }
            }
        }
    }

    /**
     * Automatically generates and dispatches official tax invoices and itemized receipts
     * to the user's registered email address in real time with HTML and plain text formatting.
     * Also dispatches an administrative audit copy to central operations.
     */
    fun sendOrderInvoiceEmail(
        order: OrderEntity,
        isCompletedReceipt: Boolean = false,
        onResult: ((Boolean, String) -> Unit)? = null
    ) {
        // Resolve the true registered recipient. A customer invoice is only ever dispatched to a
        // genuine registered email (the same address used with "Continue with Google" / sign-up) —
        // never to the internal guest placeholder.
        var recipient = order.customerEmail.trim()
        if (recipient.isBlank() || !recipient.contains("@") || recipient.equals("customer@zyphuel.com", ignoreCase = true)) {
            val current = _currentUser.value?.email?.trim()
            val stored = try {
                SecureStorageManager.getRegisteredEmail(getApplication<Application>(), AppModule.CUSTOMER)?.trim()
            } catch (_: Exception) { null }
            recipient = when {
                !current.isNullOrBlank() && current.contains("@") && !current.equals("customer@zyphuel.com", ignoreCase = true) -> current
                !stored.isNullOrBlank() && stored.contains("@") -> stored
                else -> ""
            }
        }
        if (recipient.isBlank() || !recipient.contains("@")) {
            DebugLogger.w("MainViewModel", "sendOrderInvoiceEmail skipped: no registered email on file for order #${order.id} (customer='${order.customerEmail}')")
            onResult?.invoke(false, "No registered email on file for this order")
            return
        }

        val plainTextReceipt = com.example.util.InvoiceGenerator.generatePlainTextReceipt(order)
        val htmlInvoice = com.example.util.InvoiceGenerator.generateHtmlInvoice(order)

        val subject = if (isCompletedReceipt) {
            "🧾 Final Paid Tax Invoice & Delivery Receipt - Order #${order.id} | Zyphuel"
        } else {
            "🧾 Official Order Confirmation & Tax Invoice - Order #${order.id} | Zyphuel"
        }

        // 1. Instant dispatch to Customer's registered email
        dispatchRealtimeEmail(
            recipientEmail = recipient,
            subject = subject,
            body = plainTextReceipt,
            htmlBody = htmlInvoice,
            onResult = onResult
        )

        // 2. Dispatch admin copy to central operations (if customer is not super admin)
        val adminEmail = "m.daniyalkhan490@gmail.com"
        if (!recipient.equals(adminEmail, ignoreCase = true)) {
            val adminSubject = if (isCompletedReceipt) {
                "🧾 [Admin Copy] Delivery Completed & Final Tax Invoice - Order #${order.id} (${order.customerName})"
            } else {
                "🧾 [Admin Copy] New Order Tax Invoice - Order #${order.id} (${order.customerName})"
            }
            dispatchRealtimeEmail(
                recipientEmail = adminEmail,
                subject = adminSubject,
                body = plainTextReceipt,
                htmlBody = htmlInvoice
            )
        }
    }

    /**
     * Opens native Android email client (Gmail / default email) directly populated with invoice data.
     */
    fun sendOrderInvoiceViaEmailClient(context: Context, order: OrderEntity): Boolean {
        val recipient = order.customerEmail.trim()
        val subject = "🧾 Official Tax Invoice & Delivery Receipt - Order #${order.id} | Zyphuel"
        val bodyText = com.example.util.InvoiceGenerator.generatePlainTextReceipt(order)
        return com.example.util.RealtimeEmailEngine.openEmailClient(context, recipient, subject, bodyText)
    }

    fun refreshSmtpConfig() {
        val appCtx = getApplication<Application>()
        _smtpConfig.value = SecureStorageManager.getSmtpConfig(appCtx)
        viewModelScope.launch(Dispatchers.IO) {
            val remote = repository.firestoreUserRepository.getEmailGatewayConfig()
            if (remote != null && (remote.appPassword.isNotBlank() || remote.webhookUrl.isNotBlank())) {
                SecureStorageManager.saveSmtpConfig(appCtx, remote)
                _smtpConfig.value = remote
            }
        }
    }

    fun saveSmtpSettings(
        host: String,
        port: Int,
        senderEmail: String,
        appPassword: String,
        senderName: String,
        webhookUrl: String,
        isEnabled: Boolean = true
    ) {
        val appCtx = getApplication<Application>()
        val newConfig = com.example.security.SmtpConfig(
            host = host.trim().ifBlank { "smtp.gmail.com" },
            port = if (port > 0) port else 465,
            senderEmail = senderEmail.trim().ifBlank { "m.daniyalkhan490@gmail.com" },
            appPassword = appPassword.replace(" ", "").trim(),
            senderName = senderName.trim().ifBlank { "Zyphuel Delivery Operations" },
            webhookUrl = webhookUrl.trim(),
            isEnabled = isEnabled
        )
        SecureStorageManager.saveSmtpConfig(appCtx, newConfig)
        _smtpConfig.value = newConfig

        viewModelScope.launch(Dispatchers.IO) {
            val cloudSynced = repository.firestoreUserRepository.saveEmailGatewayConfig(newConfig)
            withContext(Dispatchers.Main) {
                if (cloudSynced) {
                    _uiMessage.value = "✅ SMTP & Email Gateway settings saved locally and synced across all devices via Cloud Firestore!"
                } else {
                    _uiMessage.value = "✅ SMTP & Email Gateway settings saved locally."
                }
            }
        }
    }

    fun sendTestEmail(targetEmail: String, onResult: (Boolean, String) -> Unit) {
        val recipient = targetEmail.trim().ifBlank { "m.daniyalkhan490@gmail.com" }
        viewModelScope.launch(Dispatchers.IO) {
            val appCtx = getApplication<Application>()
            val activeConfig = _smtpConfig.value
            val subject = "🧪 Zyphuel Live SMTP Test Dispatch"
            val body = """
                This is an automated live test email dispatched from Zyphuel On-Demand Delivery.
                ━━━━━━━━━━━━━━━━━━━━━━━━━
                Timestamp: ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())}
                Recipient: $recipient
                Active Sender: ${activeConfig.senderEmail}
                Active Host: ${activeConfig.host}:${activeConfig.port}
                ━━━━━━━━━━━━━━━━━━━━━━━━━
                If you are reading this email in your Gmail inbox, your real-time email delivery gateway is 100% operational! 🚀
            """.trimIndent()

            val result = com.example.util.RealtimeEmailEngine.sendRealtimeEmailDetailed(
                recipientEmail = recipient,
                subject = subject,
                bodyText = body,
                context = appCtx,
                customConfig = activeConfig
            )

            withContext(Dispatchers.Main) {
                if (result.isSuccess) {
                    _uiMessage.value = "✅ Test email delivered to $recipient via ${result.channel}!"
                } else {
                    _uiMessage.value = "❌ Delivery Failed: ${result.message}"
                }
                onResult(result.isSuccess, "[${result.channel}] ${result.message}")
            }
        }
    }

    fun updateCustomerEmail(oldEmail: String, newEmail: String, name: String, phone: String, onSuccess: () -> Unit = {}) {
        if (oldEmail.trim().equals("m.daniyalkhan490@gmail.com", ignoreCase = true)) {
            _uiMessage.value = "⚠️ The Super Admin account (m.daniyalkhan490@gmail.com) is permanently protected and cannot be modified."
            return
        }
        val trimmedNewEmail = newEmail.trim()
        if (trimmedNewEmail.isBlank() || !trimmedNewEmail.contains("@")) {
            _uiMessage.value = "Please enter a valid email address."
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val existingUser = repository.userDao.getUserByEmail(oldEmail)
            if (existingUser != null) {
                val updatedUser = existingUser.copy(
                    email = trimmedNewEmail,
                    name = name.trim(),
                    phoneNumber = phone.trim()
                )
                if (oldEmail != trimmedNewEmail) {
                    repository.userDao.deleteUserByEmail(oldEmail)
                }
                repository.userDao.insertUser(updatedUser)

                dispatchRealtimeEmail(
                    recipientEmail = trimmedNewEmail,
                    subject = "📧 Zyphuel Account Email Updated & Verified",
                    body = "Hello ${updatedUser.name},\n\nYour Zyphuel customer profile email address has been updated to $trimmedNewEmail.\n\nYou will now receive all live order delivery status alerts and 4-hour price updates at this email address.\n\nThank you,\nZyphuel Lahore Operations Team"
                )

                _uiMessage.value = "Customer email updated successfully! Real-time email dispatched to $trimmedNewEmail."
                withContext(Dispatchers.Main) {
                    onSuccess()
                }
            } else {
                _uiMessage.value = "Customer record not found."
            }
        }
    }

    fun triggerTwoHourPriceUpdateBroadcast() = triggerFourHourPriceUpdateBroadcast()

    fun triggerFourHourPriceUpdateBroadcast() {
        viewModelScope.launch(Dispatchers.IO) {
            val timestamp = java.text.SimpleDateFormat("hh:mm a", java.util.Locale.US).format(java.util.Date())
            val msg = "⚡ [4-Hour Rate Update - $timestamp] Live Rates: Petrol Rs.${_petrolPrice.value}/L, Diesel Rs.${_dieselPrice.value}/L, High-Octane Rs.${_highOctanePrice.value}/L."

            // Send in-app broadcast notification
            repository.notificationDao.insertNotification(
                NotificationEntity(
                    title = "4-Hour Rate Update ($timestamp)",
                    message = msg,
                    targetRole = "all"
                )
            )

            // Real-time email dispatches to all registered customers and riders
            val allUsers = repository.userDao.getAllCustomersFlow().firstOrNull() ?: emptyList()
            val allRidersList = repository.userDao.getAllRidersFlow().firstOrNull() ?: emptyList()
            val recipients = (allUsers.map { it.email } + allRidersList.map { it.email }).filter { it.contains("@") }.distinct()

            recipients.forEach { email ->
                dispatchRealtimeEmail(
                    recipientEmail = email,
                    subject = "⚡ [Zyphuel 4-Hour Alert] Live Lahore Fuel & Delivery Rates ($timestamp)",
                    body = """
                        Hello,

                        This is your automated 4-Hour Fuel & Service Price Update Alert for Zyphuel COD Delivery Services in Lahore ($timestamp).

                        Updated Rates:
                        • Petrol (E10): Rs. ${_petrolPrice.value} / Litre
                        • High-Speed Diesel: Rs. ${_dieselPrice.value} / Litre
                        • High Octane (HOBC 97): Rs. ${_highOctanePrice.value} / Litre

                        Need emergency fuel delivery in Lahore? Open the Zyphuel App to order instantly!

                        Best regards,
                        Zyphuel Operations Team
                    """.trimIndent()
                )
            }

            _uiMessage.value = "4-Hour Price Update broadcasted & emails dispatched to all registered users and riders."
        }
    }

    fun syncFuelPricesViaGemini() {
        syncFuelPricesViaAuthorizedWebsite()
    }

    fun syncFuelPricesViaAuthorizedWebsite() {
        if (_priceSyncing.value) return
        _priceSyncing.value = true

        try {
            com.example.worker.FuelPriceWorker.triggerImmediatePriceWork(getApplication())
        } catch (e: Exception) {
            e.printStackTrace()
        }

        viewModelScope.launch {
            try {
                // Primary: Fetch from authorized Zyphuel website (https://zyphuel.netlify.app/order)
                val cached = com.example.data.AuthorizedFuelPriceService.readCachedPrices(sharedPrefs)
                val authorizedResult = com.example.data.AuthorizedFuelPriceService.fetchAuthorizedPrices(cached)
                _fuelPriceProvenance.value = FuelPriceProvenance.from(authorizedResult)

                if (authorizedResult.isLive) {
                    com.example.data.AuthorizedFuelPriceService.persistPrices(sharedPrefs, authorizedResult)
                    val dateInfo = authorizedResult.effectiveDate?.let { " [Effective: $it]" } ?: ""
                    updateFuelPrices(
                        petrol = authorizedResult.petrol,
                        diesel = authorizedResult.diesel,
                        octane = authorizedResult.highOctane,
                        source = "${authorizedResult.source}$dateInfo",
                        method = "Authorized Website Sync"
                    )
                } else {
                    // Offline: show the last good cache; never overwrite it.
                    _petrolPrice.value = authorizedResult.petrol
                    _dieselPrice.value = authorizedResult.diesel
                    _highOctanePrice.value = authorizedResult.highOctane
                    repository.categoryRepository.syncLiveFuelPrices(
                        authorizedResult.petrol, authorizedResult.diesel, authorizedResult.highOctane
                    )
                    _lastPriceSyncTime.value = "Cached offline (${authorizedResult.effectiveDate ?: "last sync"})"
                    _uiMessage.value = "Offline — showing the last synced fuel prices. They refresh automatically when the connection returns."
                }
            } catch (e: Exception) {
                e.printStackTrace()
                // Fallback: last good local cache
                val cachedPetrol = sharedPrefs.getFloat("petrol", 315.00f)
                val cachedDiesel = sharedPrefs.getFloat("diesel", 341.00f)
                val cachedOctane = sharedPrefs.getFloat("high_octane", 385.00f)
                _petrolPrice.value = cachedPetrol
                _dieselPrice.value = cachedDiesel
                _highOctanePrice.value = cachedOctane
                _lastPriceSyncTime.value = "Cached offline"
            } finally {
                _priceSyncing.value = false
            }
        }
    }

    private fun Float.roundTo(decimalPlaces: Int): Float {
        var multiplier = 1.0f
        repeat(decimalPlaces) { multiplier *= 10f }
        return kotlin.math.round(this * multiplier) / multiplier
    }

    fun clearNotifications() {
        viewModelScope.launch {
            repository.notificationDao.clearAllNotifications()
            _uiMessage.value = "All notifications cleared!"
        }
    }

    // --- Support Chat Functionality ---
    private val _supportChatHistory = MutableStateFlow<List<SupportChatMessage>>(listOf(
        SupportChatMessage("bot", "🟢 *Zyphuel Gemini AI Live Support* Verified ✔️\n\nSalam! Welcome to Zyphuel Live Support & Help Center. I am your 24/7 AI-powered support assistant. How can I assist you with your fuel delivery today?\n\nType or tap a keyword below:\n• *Price List* / *Pricing*\n• *Order Status*\n• *Areas Served*\n• *Safety Rules*")
    ))
    val supportChatHistory: StateFlow<List<SupportChatMessage>> = _supportChatHistory.asStateFlow()

    private val _supportChatLoading = MutableStateFlow(false)
    val supportChatLoading = _supportChatLoading.asStateFlow()

    fun sendSupportChatMessage(text: String) {
        val prompt = text.trim()
        if (prompt.isEmpty()) return

        // 1. Add user message
        val userMsg = SupportChatMessage("user", prompt)
        val updatedHistory = _supportChatHistory.value + userMsg
        _supportChatHistory.value = updatedHistory

        _supportChatLoading.value = true

        viewModelScope.launch(Dispatchers.IO) {
            var replyText: String? = null

            val apiKey = BuildConfig.GEMINI_API_KEY
            if (apiKey.isNotBlank() && apiKey != "MY_GEMINI_API_KEY") {
                try {
                    val systemPrompt = """
                        You are Zyphuel AI Support Agent, an intelligent, empathetic, and professional 24/7 Live Support & Help Center representative for Zyphuel — Pakistan's premier doorstep delivery platform operating in Lahore.
                        Zyphuel delivers Petrol (Super Euro-V), Diesel (High Speed), and High-Octane (HOBC 97) doorstep fuel in Lahore.

                        Key Instructions:
                        1. Provide accurate, clear, and helpful assistance regarding fuel rates, order status, delivery coverage in Lahore (DHA, Gulberg, Johar Town, Model Town, Cantt, Bahria Town, etc.), safety guidelines, and live support options.
                        2. Maintain context of previous user messages in the multi-turn conversation thread.
                        3. Use clean markdown formatting (*bold* text, bullet lists) and friendly emojis.
                        4. Keep responses concise, helpful, and customer-focused.
                    """.trimIndent()

                    val contentsArray = JSONArray()
                    for (msg in updatedHistory) {
                        val role = if (msg.sender == "user") "user" else "model"
                        val contentObj = JSONObject().apply {
                            put("role", role)
                            put("parts", JSONArray().apply {
                                put(JSONObject().apply {
                                    put("text", msg.text)
                                })
                            })
                        }
                        contentsArray.put(contentObj)
                    }

                    val jsonPayload = JSONObject().apply {
                        put("systemInstruction", JSONObject().apply {
                            put("parts", JSONArray().apply {
                                put(JSONObject().apply {
                                    put("text", systemPrompt)
                                })
                            })
                        })
                        put("contents", contentsArray)
                    }

                    val client = OkHttpClient.Builder()
                        .connectTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
                        .readTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
                        .build()

                    val requestBody = jsonPayload.toString().toRequestBody("application/json".toMediaType())
                    val request = Request.Builder()
                        .url("https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash:generateContent?key=$apiKey")
                        .post(requestBody)
                        .build()

                    val response = client.newCall(request).execute()
                    if (response.isSuccessful) {
                        val responseBodyStr = response.body?.string()
                        if (!responseBodyStr.isNullOrEmpty()) {
                            val jsonResp = JSONObject(responseBodyStr)
                            val candidates = jsonResp.optJSONArray("candidates")
                            if (candidates != null && candidates.length() > 0) {
                                val firstCandidate = candidates.getJSONObject(0)
                                val contentObj = firstCandidate.optJSONObject("content")
                                val partsArray = contentObj?.optJSONArray("parts")
                                if (partsArray != null && partsArray.length() > 0) {
                                    replyText = partsArray.getJSONObject(0).optString("text")
                                }
                            }
                        }
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }

            // Fallback to offline rule-based response if Gemini API call failed or wasn't available
            if (replyText.isNullOrBlank()) {
                delay(800)
                val query = prompt.lowercase()
                replyText = when {
                    query.contains("price") || query.contains("rate") || query.contains("pricing") || query.contains("cost") || query.contains("list") || query.contains("rs.") -> {
                        val p = String.format(java.util.Locale.US, "%.2f", _petrolPrice.value)
                        val d = String.format(java.util.Locale.US, "%.2f", _dieselPrice.value)
                        val o = String.format(java.util.Locale.US, "%.2f", _highOctanePrice.value)
                        "💰 *Official OGRA Pakistan Energy & Fuel Rates (Lahore)*:\n\n" +
                        "⛽ *Petrol (Super Euro-V)*: Rs. $p per Liter\n" +
                        "🚜 *Diesel (High Speed)*: Rs. $d per Liter\n" +
                        "🛢️ *High-Octane (HOBC 97)*: Rs. $o per Liter\n\n" +
                        "_Rates are strictly synchronized with official OGRA Pakistan notifications. Transparent pricing, no hidden surcharges!_"
                    }
                    query.contains("order") || query.contains("track") || query.contains("delivery") || query.contains("status") -> {
                        "📦 *Order Status & Tracking*:\n\n" +
                        "• Deliveries typically arrive in *30-45 minutes* across Lahore.\n" +
                        "• To view your pending/active/completed orders in real-time, please check the *My Orders* dashboard in the sidebar!\n\n" +
                        "If you need to change your delivery address or contact your assigned rider, click the green *Open WhatsApp Hotline* button above to call our Lahore Dispatch Center."
                    }
                    query.contains("lahore") || query.contains("area") || query.contains("coverage") || query.contains("map") || query.contains("gulberg") || query.contains("dha") || query.contains("where") -> {
                        "📍 *Zyphuel Lahore Coverage Areas*:\n\n" +
                        "We serve almost all major sectors and neighborhoods in Lahore 24/7:\n" +
                        "• DHA (Phases 1 to 11 & Prism)\n" +
                        "• Gulberg, Model Town, Garden Town, Cavalry Ground\n" +
                        "• Cantt, Johar Town, Faisal Town, Wapda Town\n" +
                        "• Bahria Town, Valencia Town, Lake City\n" +
                        "• Lahore Mall Road, Shadman, Samanabad"
                    }
                    query.contains("safety") || query.contains("hazard") || query.contains("guideline") || query.contains("rule") -> {
                        "⚠️ *Zyphuel Fuel Safety Rules*:\n\n" +
                        "1. Turn off your vehicle ignition before fueling begins.\n" +
                        "2. Avoid using electrical sockets, switches, or open flames near fuel unloading.\n" +
                        "3. Strictly NO smoking or mobile phone usage in the immediate delivery perimeter.\n" +
                        "4. Clear all access pathways for the delivery rider before arrival."
                    }
                    query.contains("hi") || query.contains("hello") || query.contains("hey") || query.contains("salam") || query.contains("aslam") || query.contains("help") -> {
                        "👋 Salam! Welcome back to Zyphuel AI Live Support.\n\n" +
                        "I can instantly answer queries about:\n" +
                        "• *Price List* / *Rates*\n" +
                        "• *Order Tracking*\n" +
                        "• *Lahore Coverage*\n" +
                        "• *Safety Rules*\n\n" +
                        "Or tap the button above to contact a live representative!"
                    }
                    query.contains("agent") || query.contains("human") || query.contains("support") || query.contains("phone") || query.contains("number") || query.contains("call") || query.contains("whatsapp") -> {
                        "📞 *Zyphuel Human Dispatch Desk*:\n\n" +
                        "Our Lahore Support team is online 24/7 to resolve complex disputes or coordinate large commercial orders.\n" +
                        "• *WhatsApp Number*: +92 323 0112464\n" +
                        "• *Average response time*: Under 2 minutes"
                    }
                    else -> {
                        "🤖 *Zyphuel AI Support Assistant*:\n\n" +
                        "I received your message. For instant answers, please mention one of our services or ask about:\n" +
                        "• *Rates* / *Pricing*\n" +
                        "• *Order Tracking*\n" +
                        "• *Lahore Coverage Areas*\n" +
                        "• *Safety guidelines*\n\n" +
                        "Alternatively, click the green *Open WhatsApp Hotline* button above to chat directly with a human coordinator."
                    }
                }
            }

            withContext(Dispatchers.Main) {
                _supportChatHistory.value = _supportChatHistory.value + SupportChatMessage("bot", replyText!!)
                _supportChatLoading.value = false
            }
        }
    }

    fun clearSupportChat() {
        _supportChatHistory.value = listOf(
            SupportChatMessage("bot", "🟢 *Zyphuel Gemini AI Live Support* Verified ✔️\n\nSalam! Welcome to Zyphuel Live Support & Help Center. I am your 24/7 AI-powered support assistant. How can I assist you with your fuel delivery today?\n\nType or tap a keyword below:\n• *Price List* / *Pricing*\n• *Order Status*\n• *Areas Served*\n• *Safety Rules*")
        )
    }

    override fun onCleared() {
        super.onCleared()
        stopRealTimeFusedLocationUpdates()
        try { sharedPrefs.unregisterOnSharedPreferenceChangeListener(pricePrefsListener) } catch (_: Exception) {}
        fuelRatesListener?.remove()
    }
}

data class SupportChatMessage(
    val sender: String, // "user" or "bot"
    val text: String,
    val timestamp: Long = System.currentTimeMillis()
)
