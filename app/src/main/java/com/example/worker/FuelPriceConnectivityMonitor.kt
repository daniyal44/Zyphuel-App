package com.example.worker

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import com.example.util.DebugLogger
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Triggers an immediate fuel-price sync as soon as a usable network appears.
 *
 * WorkManager's CONNECTED constraint covers deferred background work; this closes
 * the remaining gap: the app is open while offline, the cached prices stay visible,
 * and the moment connectivity returns a one-time sync is enqueued automatically.
 */
object FuelPriceConnectivityMonitor {

    private val started = AtomicBoolean(false)

    @Volatile
    private var wasOffline = false

    fun start(context: Context) {
        if (!started.compareAndSet(false, true)) return
        val appContext = context.applicationContext
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        if (cm == null) {
            DebugLogger.w("FuelPriceConnectivityMonitor", "ConnectivityManager unavailable")
            return
        }
        try {
            // If the app starts offline, a later onAvailable is a real reconnection.
            wasOffline = try {
                val caps = cm.getNetworkCapabilities(cm.activeNetwork)
                caps == null || !caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)
            } catch (_: Exception) {
                false
            }

            cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onLost(network: Network) {
                    wasOffline = true
                }

                override fun onAvailable(network: Network) {
                    // Ignore the callback fired immediately at registration; only a
                    // genuine offline -> online transition should enqueue work.
                    if (!wasOffline) return
                    wasOffline = false
                    DebugLogger.i(
                        "FuelPriceConnectivityMonitor",
                        "Network restored — requesting fuel price sync"
                    )
                    // The worker is unique + throttled, so repeated callbacks are safe.
                    FuelPriceWorker.triggerImmediatePriceWork(appContext)
                }
            })
            DebugLogger.i("FuelPriceConnectivityMonitor", "Watching for connectivity restoration")
        } catch (e: Exception) {
            DebugLogger.e(
                "FuelPriceConnectivityMonitor",
                "Unable to observe connectivity: ${e.message}",
                e
            )
        } catch (t: Throwable) {
            DebugLogger.e(
                "FuelPriceConnectivityMonitor",
                "Connectivity observer error: ${t.message}",
                t
            )
        }
    }
}
