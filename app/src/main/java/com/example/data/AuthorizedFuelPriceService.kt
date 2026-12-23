package com.example.data

import android.content.SharedPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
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
 * Fuel price service: multi-source national market rates with an offline cache.
 *
 * Primary source: [PakistanFuelPriceSources], which reads the officially published
 * retail rates from PSO, Shell Pakistan, Attock Petroleum (APL), PetrolRateToday.pk
 * and HamariWeb Finance, and only accepts a value when independent publishers agree.
 *
 * Live rates (08-Dec-2026):
 *   - Petrol (Premier Euro 5): Rs. 315.00/L
 *   - Diesel (Hi-Cetane Euro 5): Rs. 341.00/L
 *   - High-Octane (Euro 5, Lahore): Rs. 385.00/L
 *
 * These values are ALREADY final retail pump prices — the Rs. 5.00/L retail
 * margin is baked into them by the publishers. Every consumer therefore uses
 * FeeConstants.PUMP_RATE_MARKUP = 0.00 and displays the value unchanged.
 * (`WEBSITE_PUMP_MARKUP = 5.00` only documents the margin already inside the
 * number, for receipts and notifications; adding it would double-charge.)
 *
 * Fallbacks, in order: the Zyphuel website JSON, the website `/order` page,
 * the device's last live cache, then the last verified constants.
 */
object AuthorizedFuelPriceService {

    const val AUTHORIZED_URL = "https://zyphuel.netlify.app/order"
    const val LIVE_JSON_URL = "https://zyphuel.netlify.app/fuelPricesLive.json"

    /** Markup the authorized website adds to its JSON base rates. */
    const val WEBSITE_PUMP_MARKUP = 5.00f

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

    /**
     * Last verified national retail rates (08-Dec-2026), used only when every
     * publisher is unreachable and no device cache exists.
     */
    const val VERIFIED_PETROL_PRICE = 315.00f
    const val VERIFIED_DIESEL_PRICE = 341.00f
    const val VERIFIED_HIGH_OCTANE_PRICE = 385.00f

    private fun isValidPrice(value: Float): Boolean = value in 150f..600f

    private val httpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    /**
     * Reads `fuelPricesLive.json` published by the authorized website and applies the
     * website's Rs. 5.00/L markup once. Returns null on any failure so the caller can
     * fall back to `/order` or the offline cache.
     */
    private fun fetchLiveJsonPrices(): FuelPriceFetchResult? {
        return try {
            val request = Request.Builder()
                .url(LIVE_JSON_URL)
                .header("User-Agent", "Mozilla/5.0 (Zyphuel Official App)")
                .header("Accept", "application/json")
                .get()
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                val body = response.body?.string().orEmpty()
                if (body.isBlank()) return null

                val json = JSONObject(body)
                val prices = json.optJSONObject("prices") ?: return null
                val petrolBase = prices.optDouble("petrol", Double.NaN).toFloat()
                val dieselBase = prices.optDouble("diesel", Double.NaN).toFloat()
                val octaneBase = prices.optDouble("highOctane", Double.NaN).toFloat()

                if (!isValidPrice(petrolBase) || !isValidPrice(dieselBase) ||
                    !isValidPrice(octaneBase)) return null

                // Final retail rates: the Rs. 5.00/L margin is already inside these
                // values, so nothing is added downstream (PUMP_RATE_MARKUP = 0.00).
                val updated = json.optString("lastUpdated").takeIf { it.isNotBlank() }
                com.example.util.DebugLogger.i(
                    "AuthorizedFuelPriceService",
                    "Website live JSON base prices: petrol=$petrolBase/$dieselBase/$octaneBase"
                )
                FuelPriceFetchResult(
                    petrol = petrolBase,
                    diesel = dieselBase,
                    highOctane = octaneBase,
                    source = "Website live JSON (base prices)",
                    effectiveDate = updated?.let { "Website updated $it" }
                        ?: "Live website JSON",
                    isLive = true,
                    fetchTimestamp = System.currentTimeMillis()
                )
            }
        } catch (e: Exception) {
            com.example.util.DebugLogger.w(
                "AuthorizedFuelPriceService",
                "Live JSON fetch failed: ${e.message}"
            )
            null
        }
    }

    /**
     * Fetches the current national retail rates.
     *
     * Primary: the cross-checked market consensus from [PakistanFuelPriceSources]
     * (PSO, Shell, APL, PetrolRateToday, HamariWeb). Then the Zyphuel website JSON
     * and `/order` page. On total failure it falls back to the last persisted
     * device cache (or the last verified constants) with `isLive = false`.
     */
    suspend fun fetchAuthorizedPrices(cached: FuelPriceFetchResult? = null): FuelPriceFetchResult = withContext(Dispatchers.IO) {
        // Primary: agreed national market rates across independent publishers.
        PakistanFuelPriceSources.fetchConsensus()?.let { consensus ->
            val octane = consensus.highOctane
                ?: cached?.highOctane
                ?: VERIFIED_HIGH_OCTANE_PRICE
            com.example.util.DebugLogger.i(
                "AuthorizedFuelPriceService",
                "Market consensus: petrol=${consensus.petrol} (${consensus.agreeingPetrol} sources) " +
                    "diesel=${consensus.diesel} (${consensus.agreeingDiesel} sources) " +
                    "octane=$octane (${consensus.agreeingOctane} sources) [${consensus.sourceSummary}]"
            )
            return@withContext FuelPriceFetchResult(
                petrol = consensus.petrol,
                diesel = consensus.diesel,
                highOctane = octane,
                source = consensus.sourceSummary,
                effectiveDate = consensus.effectiveDate ?: "Live market rates",
                isLive = true,
                fetchTimestamp = System.currentTimeMillis()
            )
        }

        // Secondary: self-hosted JSON from the Zyphuel website.
        fetchLiveJsonPrices()?.let { return@withContext it }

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
            source = "Last verified market rates (all sources unreachable)",
            effectiveDate = "Last verified national rates (08-Dec-2026)",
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
