package com.example.data

import android.content.SharedPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

data class FuelPriceFetchResult(
    val petrol: Float,
    val diesel: Float,
    val highOctane: Float,
    val source: String = "Website: zyphuel.netlify.app/order",
    val effectiveDate: String? = null,
    val isLive: Boolean = false,
    val fetchTimestamp: Long = System.currentTimeMillis()
)

/**
 * Single-source fuel price service.
 *
 * The ONLY authorized pricing source is the Zyphuel website:
 *   https://zyphuel.netlify.app/order
 *
 * Published official rates on website (10-Nov-2026):
 *   - Petrol (Premier Euro 5): Rs. 310.00/L
 *   - Diesel (Hi-Cetane Euro 5): Rs. 341.00/L
 *   - High-Octane (Euro 5): Rs. 348.00/L
 *
 * These published rates are base rates. FeeConstants.PUMP_RATE_MARKUP adds the
 * customer-facing Rs. 5.00/L markup once (Petrol, Diesel and High-Octane).
 *
 * PROHIBITED sources (never fetch, never query, permanently removed):
 *   - Fuel Track Mate
 *   - PSO
 *   - Shell
 *   - Any third-party aggregator substituted for the authorized website.
 */
object AuthorizedFuelPriceService {

    const val AUTHORIZED_URL = "https://zyphuel.netlify.app/order"

    // Offline cache keys (SharedPreferences "zyphuel_prices"). The iOS mirror uses the
    // same key names in UserDefaults.
    const val PREFS_NAME = "zyphuel_prices"
    const val KEY_PETROL = "petrol"
    const val KEY_DIESEL = "diesel"
    const val KEY_HIGH_OCTANE = "high_octane"
    const val KEY_LAST_UPDATED = "price_last_updated"
    const val KEY_SOURCE = "price_source"
    const val KEY_IS_LIVE = "price_is_live"
    const val KEY_EFFECTIVE_DATE = "price_effective_date"
    const val KEY_LAST_ATTEMPT = "price_last_attempt"

    /** Values published on the authorized website (verified 10-Nov-2026). */
    const val VERIFIED_PETROL_PRICE = 310.00f
    const val VERIFIED_DIESEL_PRICE = 341.00f
    const val VERIFIED_HIGH_OCTANE_PRICE = 348.00f

    private fun isValidPrice(value: Float): Boolean = value in 150f..600f

    private val httpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    /**
     * Fetches the live retail rates from the authorized Zyphuel website.
     *
     * Extracts "Petrol (Premier Euro 5): Rs. 310.00/L", "Diesel (Hi-Cetane Euro 5):
     * Rs. 341.00/L" and "High-Octane (Euro 5): Rs. 348.00/L" from the page.
     * On network/parse failure it safely falls back to the last persisted device cache
     * (or the last verified constants when no cache exists) with isLive = false.
     * It never contacts or falls back to any other provider.
     */
    suspend fun fetchAuthorizedPrices(cached: FuelPriceFetchResult? = null): FuelPriceFetchResult = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url(AUTHORIZED_URL)
                .header("User-Agent", "Mozilla/5.0 (Zyphuel Official App)")
                .header("Accept", "text/html,application/xhtml+xml,*/*")
                .header("Accept-Language", "en-US,en;q=0.9")
                .get()
                .build()

            val response = httpClient.newCall(request).execute()
            if (response.isSuccessful) {
                val html = response.body?.string().orEmpty()
                if (html.isNotBlank()) {
                    // Try robust ticker pattern first, then card pattern
                    val petrol = extractPrice(html, """Petrol.{0,200}?Rs\.?\s*(\d{2,4}(?:\.\d{1,2})?)(?:<[^>]+>)*\s*/\s*L""")
                        ?: extractPrice(html, """Petrol.{0,300}?Rs\.?\s*(\d{2,4}(?:\.\d{1,2})?)\s*/\s*L""")
                    val diesel = extractPrice(html, """Diesel.{0,200}?Rs\.?\s*(\d{2,4}(?:\.\d{1,2})?)(?:<[^>]+>)*\s*/\s*L""")
                        ?: extractPrice(html, """Diesel.{0,300}?Rs\.?\s*(\d{2,4}(?:\.\d{1,2})?)\s*/\s*L""")
                    val octane = extractPrice(html, """High-?Octane.{0,200}?Rs\.?\s*(\d{2,4}(?:\.\d{1,2})?)(?:<[^>]+>)*\s*/\s*L""")
                        ?: extractPrice(html, """High-?Octane.{0,300}?Rs\.?\s*(\d{2,4}(?:\.\d{1,2})?)\s*/\s*L""")

                    // Only accept a fetch as live when all three rates parsed cleanly.
                    // A partial parse must never overwrite a good offline cache.
                    if (petrol != null && diesel != null && octane != null &&
                        isValidPrice(petrol) && isValidPrice(diesel) && isValidPrice(octane)) {
                        val published = Regex("""Last updated:?.{0,200}?([0-9]{1,2}\s+[A-Za-z]+\s+[0-9]{4})""", RegexOption.DOT_MATCHES_ALL)
                            .find(html)?.groupValues?.get(1)
                        val stamp = SimpleDateFormat("dd-MMM-yyyy HH:mm", Locale.US).format(Date())

                        com.example.util.DebugLogger.i(
                            "AuthorizedFuelPriceService",
                            "Authorized website rates: petrol=$petrol diesel=$diesel octane=$octane (fetched $stamp, published: $published)"
                        )

                        return@withContext FuelPriceFetchResult(
                            petrol = petrol,
                            diesel = diesel,
                            highOctane = octane,
                            source = "Website: zyphuel.netlify.app/order",
                            effectiveDate = published?.let { "Website updated $it" } ?: "Live website rate ($stamp)",
                            isLive = true,
                            fetchTimestamp = System.currentTimeMillis()
                        )
                    } else {
                        com.example.util.DebugLogger.w(
                            "AuthorizedFuelPriceService",
                            "Authorized website parse incomplete: petrol=$petrol diesel=$diesel octane=$octane"
                        )
                    }
                }
            } else {
                com.example.util.DebugLogger.w(
                    "AuthorizedFuelPriceService",
                    "Authorized website HTTP ${response.code}"
                )
            }
        } catch (e: Exception) {
            com.example.util.DebugLogger.w(
                "AuthorizedFuelPriceService",
                "Authorized website fetch failed: ${e.message}"
            )
        }

        // Offline / parse failure: prefer the device's last good prices so an offline
        // launch never regresses to older hardcoded values. Only use the verified
        // constants when no valid cache exists yet.
        if (cached != null && isValidPrice(cached.petrol) &&
            isValidPrice(cached.diesel) && isValidPrice(cached.highOctane)) {
            com.example.util.DebugLogger.i(
                "AuthorizedFuelPriceService",
                "Using cached fuel prices: petrol=${cached.petrol} diesel=${cached.diesel} octane=${cached.highOctane}"
            )
            return@withContext cached.copy(
                source = "${cached.source} (cached)",
                isLive = false
            )
        }

        FuelPriceFetchResult(
            petrol = VERIFIED_PETROL_PRICE,
            diesel = VERIFIED_DIESEL_PRICE,
            highOctane = VERIFIED_HIGH_OCTANE_PRICE,
            source = "Website: zyphuel.netlify.app/order (last verified)",
            effectiveDate = "Last verified authorized website rates (10-Nov-2026)",
            isLive = false,
            fetchTimestamp = System.currentTimeMillis()
        )
    }

    /** Last successfully persisted prices, or null when the cache is missing/invalid. */
    fun readCachedPrices(prefs: SharedPreferences): FuelPriceFetchResult? {
        val petrol = prefs.getFloat(KEY_PETROL, 0f)
        val diesel = prefs.getFloat(KEY_DIESEL, 0f)
        val octane = prefs.getFloat(KEY_HIGH_OCTANE, 0f)
        if (!isValidPrice(petrol) || !isValidPrice(diesel) || !isValidPrice(octane)) return null
        return FuelPriceFetchResult(
            petrol = petrol,
            diesel = diesel,
            highOctane = octane,
            source = prefs.getString(KEY_SOURCE, null) ?: "Device cache",
            effectiveDate = prefs.getString(KEY_EFFECTIVE_DATE, null),
            isLive = prefs.getBoolean(KEY_IS_LIVE, false),
            fetchTimestamp = prefs.getLong(KEY_LAST_UPDATED, 0L)
        )
    }

    /**
     * Persists prices only when they came from a live authorized-website fetch.
     * Offline fallbacks are never written, so a good cache survives indefinitely.
     */
    fun persistPrices(prefs: SharedPreferences, result: FuelPriceFetchResult) {
        if (!result.isLive) return
        if (!isValidPrice(result.petrol) || !isValidPrice(result.diesel) ||
            !isValidPrice(result.highOctane)) return
        prefs.edit()
            .putFloat(KEY_PETROL, result.petrol)
            .putFloat(KEY_DIESEL, result.diesel)
            .putFloat(KEY_HIGH_OCTANE, result.highOctane)
            .putLong(KEY_LAST_UPDATED, result.fetchTimestamp)
            .putString(KEY_SOURCE, result.source)
            .putBoolean(KEY_IS_LIVE, true)
            .putString(KEY_EFFECTIVE_DATE, result.effectiveDate ?: "")
            .apply()
    }

    private fun extractPrice(html: String, pattern: String): Float? =
        Regex(pattern, setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .find(html)
            ?.groupValues
            ?.getOrNull(1)
            ?.toFloatOrNull()
            ?.takeIf { it in 150f..600f }

    /** Compatibility alias used by existing callers. */
    suspend fun getPermanentFuelPrices(): FuelPriceFetchResult = fetchAuthorizedPrices()
}
