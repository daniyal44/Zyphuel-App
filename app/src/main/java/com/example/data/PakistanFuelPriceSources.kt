package com.example.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.round

/**
 * One publisher's view of the national retail fuel rates.
 * Any field may be null when that publisher does not quote the product
 * (for example Shell does not publish Hi-Octane).
 */
data class FuelSourceQuote(
    val source: String,
    val petrol: Float? = null,
    val diesel: Float? = null,
    val highOctane: Float? = null,
    val effectiveDate: String? = null
)

/**
 * Cross-checked national rates. [agreeingPetrol] etc. record how many
 * independent publishers landed in the winning cluster, so the UI/logs can
 * show how trustworthy the value is.
 */
data class MarketPriceConsensus(
    val petrol: Float,
    val diesel: Float,
    val highOctane: Float?,
    val agreeingPetrol: Int,
    val agreeingDiesel: Int,
    val agreeingOctane: Int,
    val sources: List<String>,
    val effectiveDate: String?
) {
    /** e.g. "PSO + Shell + PetrolRateToday + HamariWeb". */
    val sourceSummary: String
        get() = "Market: " + sources.joinToString(" + ")
}

/**
 * Multi-source Pakistani fuel price engine.
 *
 * Reads the officially published retail rates from five independent publishers
 * and only accepts a value when the sources agree:
 *
 *  - **PSO**  — https://psopk.com/en/fuels/fuel-prices (server-rendered table:
 *    `PREMIER EURO 5`, `HI-CETANE DIESEL EURO 5`, per-city `Octane Euro 5`).
 *  - **Shell Pakistan** — `shell-station-price-board.model.json` (AEM model JSON
 *    carrying the price table as escaped HTML).
 *  - **Attock Petroleum (APL)** — `locator-data/GasStations.js` (per-station
 *    `PMGPrice` / `HSDPrice` feed; the median station price is used).
 *  - **PetrolRateToday.pk** — `data-price-state="YYYY-MM-DD/<petrol>"` plus the
 *    diesel card.
 *  - **HamariWeb Finance** — petrol/diesel figures in the page's price summary.
 *
 * Petrol and High-Speed Diesel are countrywide ceiling prices, so at least two
 * publishers must agree ([MIN_PETROL_DIESEL_SOURCES]). Hi-Octane is quoted city
 * by city, so it comes from PSO for the delivery city ([DELIVERY_CITY]).
 *
 * Everything here is best-effort: a publisher that times out, changes markup or
 * returns an implausible value is simply dropped from the vote. When no cluster
 * reaches the required agreement the caller falls back to the offline cache.
 */
object PakistanFuelPriceSources {

    const val PSO_URL = "https://psopk.com/en/fuels/fuel-prices"
    const val SHELL_MODEL_URL =
        "https://www.shell.com.pk/shell-stations/shell-station-price-board.model.json"
    const val APL_DATA_URL = "https://www.apl.com.pk/locator-data/GasStations.js"
    const val PETROL_RATE_TODAY_URL = "https://petrolratetoday.pk/"
    const val HAMARIWEB_URL = "https://hamariweb.com/finance/petrol-prices-in-pakistan/"

    /** Depot city. PSO publishes Hi-Octane per city, so this row wins. */
    const val DELIVERY_CITY = "Lahore"

    private const val MIN_PETROL_DIESEL_SOURCES = 2
    private const val MIN_OCTANE_SOURCES = 1
    private const val AGREEMENT_TOLERANCE = 1.5f
    private const val MIN_PRICE = 150f
    private const val MAX_PRICE = 600f

    private const val BROWSER_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/122.0.0.0 Safari/537.36"

    private val http by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    // ------------------------------------------------------------------ fetch

    private fun get(url: String, accept: String): String? = try {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", BROWSER_UA)
            .header("Accept", accept)
            .header("Accept-Language", "en-US,en;q=0.9")
            .get()
            .build()
        http.newCall(request).execute().use { response ->
            if (response.isSuccessful) {
                response.body?.string()?.takeIf { it.isNotBlank() }
            } else {
                com.example.util.DebugLogger.w(
                    "PakistanFuelPriceSources", "$url -> HTTP ${response.code}"
                )
                null
            }
        }
    } catch (e: Exception) {
        com.example.util.DebugLogger.w(
            "PakistanFuelPriceSources", "$url unreachable: ${e.message}"
        )
        null
    }

    /**
     * Fetches every publisher in parallel and returns the cross-checked rates,
     * or null when petrol/diesel cannot be agreed on by enough sources.
     */
    suspend fun fetchConsensus(): MarketPriceConsensus? = withContext(Dispatchers.IO) {
        val quotes = coroutineScope {
            listOf(
                async { get(PSO_URL, "text/html,application/xhtml+xml,*/*")?.let { parsePso(it) } },
                async { get(SHELL_MODEL_URL, "application/json,text/plain,*/*")?.let { parseShell(it) } },
                async { get(APL_DATA_URL, "application/javascript,text/javascript,*/*")?.let { parseApl(it) } },
                async { get(PETROL_RATE_TODAY_URL, "text/html,*/*")?.let { parsePetrolRateToday(it) } },
                async { get(HAMARIWEB_URL, "text/html,*/*")?.let { parseHamariWeb(it) } }
            ).awaitAll().filterNotNull()
        }

        if (quotes.isEmpty()) {
            com.example.util.DebugLogger.w(
                "PakistanFuelPriceSources", "No publisher responded; keeping the offline cache"
            )
            return@withContext null
        }

        com.example.util.DebugLogger.i(
            "PakistanFuelPriceSources",
            "Quotes: " + quotes.joinToString("; ") {
                "${it.source}(p=${it.petrol},d=${it.diesel},o=${it.highOctane})"
            }
        )

        return@withContext consensusOf(quotes).also { consensus ->
            if (consensus == null) {
                com.example.util.DebugLogger.w(
                    "PakistanFuelPriceSources",
                    "No agreed national rates from ${quotes.size} publisher(s); " +
                        "keeping the offline cache"
                )
            }
        }
    }

    /**
     * Applies the agreement rule to already-fetched [quotes]. Split out of
     * [fetchConsensus] so the clustering/median math can be unit-tested without
     * touching the network.
     *
     * Returns null when fewer than [MIN_PETROL_DIESEL_SOURCES] publishers agree
     * on petrol or diesel, which tells the caller to keep the offline cache.
     */
    internal fun consensusOf(quotes: List<FuelSourceQuote>): MarketPriceConsensus? {
        if (quotes.isEmpty()) return null

        val petrol = agree(
            quotes.mapNotNull { quote -> quote.petrol?.let { quote.source to it } },
            MIN_PETROL_DIESEL_SOURCES
        )
        val diesel = agree(
            quotes.mapNotNull { quote -> quote.diesel?.let { quote.source to it } },
            MIN_PETROL_DIESEL_SOURCES
        )
        val octane = agree(
            quotes.mapNotNull { quote -> quote.highOctane?.let { quote.source to it } },
            MIN_OCTANE_SOURCES
        )

        if (petrol == null || diesel == null) return null

        val sources = buildList {
            addAll(petrol.sources)
            addAll(diesel.sources)
            octane?.sources?.let { addAll(it) }
        }.distinct()

        return MarketPriceConsensus(
            petrol = petrol.value,
            diesel = diesel.value,
            highOctane = octane?.value,
            agreeingPetrol = petrol.sources.size,
            agreeingDiesel = diesel.sources.size,
            agreeingOctane = octane?.sources?.size ?: 0,
            sources = sources,
            effectiveDate = quotes.firstNotNullOfOrNull { it.effectiveDate }
        )
    }

    // ------------------------------------------------------------- consensus

    private data class AgreedValue(val value: Float, val sources: List<String>)

    /**
     * Picks the largest cluster of quotes that sit within [AGREEMENT_TOLERANCE]
     * of each other and returns its median. A single outlier (a station-level
     * feed, a stale mirror) can therefore never move the displayed price.
     */
    private fun agree(values: List<Pair<String, Float>>, minSources: Int): AgreedValue? {
        if (values.isEmpty()) return null
        var best = emptyList<Pair<String, Float>>()
        for ((_, anchor) in values) {
            val cluster = values.filter { abs(it.second - anchor) <= AGREEMENT_TOLERANCE }
            if (cluster.size > best.size) best = cluster
        }
        if (best.size < minSources) return null
        val sorted = best.map { it.second }.sorted()
        val median = if (sorted.size % 2 == 1) {
            sorted[sorted.size / 2]
        } else {
            (sorted[sorted.size / 2 - 1] + sorted[sorted.size / 2]) / 2f
        }
        return AgreedValue(round2(median), best.map { it.first }.distinct())
    }

    // --------------------------------------------------------------- parsers

    /** PSO product table: `<td>PREMIER EURO 5</td><td>Rs.315/Ltr</td>`. */
    private fun parsePso(html: String): FuelSourceQuote? {
        val petrol = psoProduct(html, "PREMIER EURO 5")
        val diesel = psoProduct(html, "HI-CETANE DIESEL EURO 5")
        val octane = psoCityOctane(html, DELIVERY_CITY)
            ?: psoFirstCityOctane(html)
        if (petrol == null && diesel == null && octane == null) return null
        val date = Regex(
            """Effective\s*From:\s*([A-Za-z]{3,9}\s+\d{1,2},?\s+\d{4})""",
            RegexOption.IGNORE_CASE
        ).find(html)?.groupValues?.get(1)?.replace(Regex("\\s+"), " ")?.trim()
        return FuelSourceQuote("PSO", petrol, diesel, octane, date?.let { "PSO effective $it" })
    }

    private fun psoProduct(html: String, product: String): Float? = Regex(
        """<td[^>]*>\s*${Regex.escape(product)}\s*</td>\s*<td[^>]*>\s*Rs\.?\s*([\d.]+)""",
        RegexOption.IGNORE_CASE
    ).find(html)?.groupValues?.get(1)?.toFloatOrNull().sane()

    private fun psoCityOctane(html: String, city: String): Float? = Regex(
        """<td[^>]*>\s*Octane\s*Euro\s*5\s*\(\s*${Regex.escape(city)}\s*\)\s*</td>\s*<td[^>]*>\s*([\d.]+)""",
        RegexOption.IGNORE_CASE
    ).find(html)?.groupValues?.get(1)?.toFloatOrNull().sane()

    private fun psoFirstCityOctane(html: String): Float? = Regex(
        """<td[^>]*>\s*Octane\s*Euro\s*5\s*\([^)]+\)\s*</td>\s*<td[^>]*>\s*([\d.]+)""",
        RegexOption.IGNORE_CASE
    ).find(html)?.groupValues?.get(1)?.toFloatOrNull().sane()

    /**
     * Shell's AEM model JSON embeds the price table as escaped HTML
     * (`\u003Ctd\u003ESuper\u003C/td\u003E...`). Unescape it and read the rows.
     */
    private fun parseShell(body: String): FuelSourceQuote? {
        // The AEM model JSON escapes the table once or twice (`\u003Ctd\u003E` or
        // `\\u003Ctd\\u003E`), so collapse any number of backslashes
        // before the escape sequence.
        val html = body
            .replace(Regex("""\\+u003[cC]"""), "<")
            .replace(Regex("""\\+u003[eE]"""), ">")
            .replace(Regex("""\\+[rn]"""), " ")
        val petrol = shellRow(html, "Super") ?: shellRow(html, "Super Petrol")
        val diesel = shellRow(html, "Diesel") ?: shellRow(html, "Hi-Speed Diesel")
        if (petrol == null && diesel == null) return null
        return FuelSourceQuote("Shell", petrol, diesel, null, null)
    }

    private fun shellRow(html: String, product: String): Float? = Regex(
        """<td[^>]*>\s*${Regex.escape(product)}\s*</td>\s*<td[^>]*>\s*(?:Rs\.?\s*)?(\d{3}(?:\.\d{1,2})?)""",
        RegexOption.IGNORE_CASE
    ).find(html)?.groupValues?.get(1)?.toFloatOrNull().sane()

    /**
     * APL publishes one record per filling station (`GasStations = [ ... ];`).
     * Station prices vary slightly by location, so the median is used.
     */
    private fun parseApl(body: String): FuelSourceQuote? {
        val start = body.indexOf('[')
        val end = body.lastIndexOf(']')
        if (start < 0 || end <= start) return null
        return try {
            val stations = JSONArray(body.substring(start, end + 1))
            val pmg = ArrayList<Float>(stations.length())
            val hsd = ArrayList<Float>(stations.length())
            for (i in 0 until stations.length()) {
                val station = stations.optJSONObject(i) ?: continue
                station.optString("PMGPrice").toFloatOrNull().sane()?.let { pmg.add(it) }
                station.optString("HSDPrice").toFloatOrNull().sane()?.let { hsd.add(it) }
            }
            if (pmg.isEmpty() && hsd.isEmpty()) return null
            FuelSourceQuote("APL", median(pmg), median(hsd), null, null)
        } catch (e: Exception) {
            com.example.util.DebugLogger.w(
                "PakistanFuelPriceSources", "APL feed parse failed: ${e.message}"
            )
            null
        }
    }

    /** `<main id="todaysprice" data-price-state="2026-12-08/315.00">`. */
    private fun parsePetrolRateToday(html: String): FuelSourceQuote? {
        val state = Regex(
            """data-price-state="(\d{4}-\d{2}-\d{2})/([\d.]+)""""
        ).find(html)
        val petrol = state?.groupValues?.get(2)?.toFloatOrNull().sane()
            ?: Regex(
                """Petrol price in Pakistan today is Rs\s*([\d.]+)""",
                RegexOption.IGNORE_CASE
            ).find(html)?.groupValues?.get(1)?.toFloatOrNull().sane()
        val diesel = Regex(
            """High-Speed\s+Diesel.{0,300}?Rs\s*([\d.]+)\s*/\s*L""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        ).find(html)?.groupValues?.get(1)?.toFloatOrNull().sane()
            ?: Regex(
                """diesel\s*Rs\.?\s*([\d.]+)""",
                RegexOption.IGNORE_CASE
            ).find(html)?.groupValues?.get(1)?.toFloatOrNull().sane()
        if (petrol == null && diesel == null) return null
        val date = state?.groupValues?.get(1)
        return FuelSourceQuote(
            "PetrolRateToday", petrol, diesel, null,
            date?.let { "Notified $it" }
        )
    }

    /** HamariWeb publishes the summary in the page's meta description. */
    private fun parseHamariWeb(html: String): FuelSourceQuote? {
        val summary = Regex(
            """<meta\s+name="description"\s+content="([^"]+)"""",
            RegexOption.IGNORE_CASE
        ).find(html)?.groupValues?.get(1)
            ?: Regex(
                """petrol price in pakistan is.{0,120}?diesel\s*Rs\.?\s*([\d.]+)""",
                setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
            ).find(html)?.groupValues?.get(0)

        val text = summary ?: html.take(4000)
        val petrol = Regex(
            """petrol price in pakistan is\s*(?:<b>)?\s*Rs\.?\s*([\d.]+)""",
            RegexOption.IGNORE_CASE
        ).find(text)?.groupValues?.get(1)?.toFloatOrNull().sane()
        val diesel = Regex(
            """diesel\s*Rs\.?\s*([\d.]+)""",
            RegexOption.IGNORE_CASE
        ).find(text)?.groupValues?.get(1)?.toFloatOrNull().sane()
        if (petrol == null && diesel == null) return null
        return FuelSourceQuote("HamariWeb", petrol, diesel, null, null)
    }

    // --------------------------------------------------------------- helpers

    private fun Float?.sane(): Float? = this?.takeIf { it in MIN_PRICE..MAX_PRICE }

    private fun median(values: List<Float>): Float? {
        if (values.isEmpty()) return null
        val sorted = values.sorted()
        val middle = sorted.size / 2
        val median = if (sorted.size % 2 == 1) {
            sorted[middle]
        } else {
            (sorted[middle - 1] + sorted[middle]) / 2f
        }
        return round2(median)
    }

    private fun round2(value: Float): Float = round(value * 100f) / 100f
}
