package com.example.ui

import com.example.data.FuelPriceFetchResult

/**
 * Which publishers backed the fuel rates currently on screen, plus the date those
 * rates were notified.
 *
 * Surfaced in the Admin Center price card so an operator can see that the displayed
 * rate is a cross-checked consensus of independent publishers, not one scraped page.
 * Built from [FuelPriceFetchResult.source], which the market engine writes as
 * `"Market: PSO + Shell + PetrolRateToday + HamariWeb"`.
 */
data class FuelPriceProvenance(
    val source: String = "No live fetch yet",
    val effectiveDate: String? = null,
    val isLive: Boolean = false
) {
    /** True only when the rate came from the multi-publisher market vote. */
    val isMarketConsensus: Boolean
        get() = source.startsWith(MARKET_PREFIX)

    /** e.g. `["PSO", "Shell", "PetrolRateToday", "HamariWeb"]`; empty for single sources. */
    val publishers: List<String>
        get() = if (isMarketConsensus) {
            source.removePrefix(MARKET_PREFIX)
                .split(PUBLISHER_SEPARATOR)
                .map { it.trim() }
                .filter { it.isNotEmpty() }
        } else {
            emptyList()
        }

    val publisherCount: Int
        get() = publishers.size

    companion object {
        private const val MARKET_PREFIX = "Market: "
        private const val PUBLISHER_SEPARATOR = " + "

        fun from(result: FuelPriceFetchResult): FuelPriceProvenance = FuelPriceProvenance(
            source = result.source,
            effectiveDate = result.effectiveDate,
            isLive = result.isLive
        )
    }
}
