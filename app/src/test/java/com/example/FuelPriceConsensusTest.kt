package com.example

import com.example.data.FuelSourceQuote
import com.example.data.PakistanFuelPriceSources
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Covers the market-consensus rule that decides the rates the app displays.
 *
 * The rule: petrol/diesel are countrywide ceiling prices, so at least two
 * independent publishers must land within Rs. 1.50 of each other; the winning
 * cluster's **median** is shown. That makes the display immune to a single
 * station-level feed, a stale mirror or a markup-drifted page.
 *
 * These tests drive [PakistanFuelPriceSources.consensusOf] directly, so they
 * never touch the network and never depend on the live rates of the day.
 */
class FuelPriceConsensusTest {

    private fun quote(
        source: String,
        petrol: Float? = null,
        diesel: Float? = null,
        octane: Float? = null,
        date: String? = null
    ) = FuelSourceQuote(source, petrol, diesel, octane, date)

    private val consensus = PakistanFuelPriceSources

    private fun fourAgreeingPublishers() = listOf(
        quote("PSO", 315f, 341f, 385f, "PSO effective December 08, 2026"),
        quote("Shell", 315f, 341f),
        quote("PetrolRateToday", 315f, 341f, null, "Notified 2026-12-08"),
        quote("HamariWeb", 315f, 341f)
    )

    // ------------------------------------------------------------- outliers

    @Test
    fun `outlier station feed cannot shift the displayed rate`() {
        // APL quotes one price per filling station; today its median sits ~Rs. 40
        // above the national ceiling. It must be dropped, not averaged in.
        val quotes = fourAgreeingPublishers() + quote("APL", 355f, 378f)

        val result = consensus.consensusOf(quotes)

        assertEquals(315f, result!!.petrol, 0.001f)
        assertEquals(341f, result.diesel, 0.001f)
        assertEquals(4, result.agreeingPetrol)
        assertEquals(4, result.agreeingDiesel)
        assertTrue("outlier publisher must not appear in the sources", "APL" !in result.sources)
        assertEquals(
            listOf("PSO", "Shell", "PetrolRateToday", "HamariWeb"),
            result.sources
        )
    }

    @Test
    fun `outlier is rejected even when only two publishers agree`() {
        val quotes = listOf(
            quote("PSO", 315f, 341f),
            quote("Shell", 315f, 341f),
            quote("StaleMirror", 372f, 400f)
        )

        val result = consensus.consensusOf(quotes)

        assertEquals(315f, result!!.petrol, 0.001f)
        assertEquals(341f, result.diesel, 0.001f)
        assertEquals(2, result.agreeingPetrol)
        assertEquals(listOf("PSO", "Shell"), result.sources)
    }

    @Test
    fun `a single publisher is never enough to move the price`() {
        // One publisher alone (even the authoritative one) must not set the rate;
        // the caller keeps the offline cache instead.
        assertNull(consensus.consensusOf(listOf(quote("PSO", 315f, 341f, 385f))))
        assertNull(consensus.consensusOf(listOf(quote("APL", 355f, 378f))))
    }

    @Test
    fun `publishers that disagree return null so the cached rate is kept`() {
        val quotes = listOf(
            quote("PSO", 315f, 341f),
            quote("Shell", 420f, 480f),
            quote("HamariWeb", 500f, 560f)
        )

        assertNull(consensus.consensusOf(quotes))
    }

    @Test
    fun `empty quote list returns null`() {
        assertNull(consensus.consensusOf(emptyList()))
    }

    // ---------------------------------------------------- tolerance & median

    @Test
    fun `publishers within the 1-rupee-50 tolerance still agree`() {
        val quotes = listOf(
            quote("PSO", 315f, 341f),
            quote("Shell", 316.5f, 341f)
        )

        val result = consensus.consensusOf(quotes)

        assertEquals(2, result!!.agreeingPetrol)
        assertEquals(315.75f, result.petrol, 0.001f)
    }

    @Test
    fun `publishers just outside the tolerance do not agree`() {
        val quotes = listOf(
            quote("PSO", 315f, 341f),
            quote("Shell", 316.6f, 341f)
        )

        assertNull(consensus.consensusOf(quotes))
    }

    @Test
    fun `cluster median is displayed rather than an average of everyone`() {
        // Three publishers within tolerance, one wildly off: the median of the
        // agreeing cluster wins, so the outlier contributes nothing.
        val quotes = listOf(
            quote("PSO", 315f, 341f),
            quote("Shell", 315.4f, 341f),
            quote("PetrolRateToday", 316f, 341f),
            quote("StaleMirror", 359f, 341f)
        )

        val result = consensus.consensusOf(quotes)

        assertEquals(3, result!!.agreeingPetrol)
        assertEquals(315.4f, result.petrol, 0.001f)
        assertEquals(341f, result.diesel, 0.001f)
        assertEquals(4, result.agreeingDiesel)
    }

    // ---------------------------------------------------------------- octane

    @Test
    fun `octane outlier is dropped while petrol and diesel still resolve`() {
        // Hi-Octane is city-quoted, so one agreeing publisher is enough — but a
        // value outside the tolerance must still be ignored.
        val quotes = listOf(
            quote("PSO", 315f, 341f, 385f),
            quote("PetrolRateToday", 315f, 341f, 399f)
        )

        val result = consensus.consensusOf(quotes)

        assertEquals(385f, result!!.highOctane!!, 0.001f)
        assertEquals(1, result.agreeingOctane)
    }

    @Test
    fun `missing octane does not block the national rates`() {
        val quotes = listOf(
            quote("PSO", 315f, 341f),
            quote("Shell", 315f, 341f)
        )

        val result = consensus.consensusOf(quotes)

        assertNull("octane is optional", result!!.highOctane)
        assertEquals(0, result.agreeingOctane)
        assertEquals(315f, result.petrol, 0.001f)
    }

    // ---------------------------------------------------------- live fixture

    @Test
    fun `current five-publisher market resolves to the published rates`() {
        // Fixture captured 2026-12-08 from the five real publishers.
        val quotes = fourAgreeingPublishers() + quote("APL", 317.07f, 343.07f)

        val result = consensus.consensusOf(quotes)!!

        assertEquals(315f, result.petrol, 0.001f)
        assertEquals(341f, result.diesel, 0.001f)
        assertEquals(385f, result.highOctane!!, 0.001f)
        assertEquals(4, result.agreeingPetrol)
        assertEquals(4, result.agreeingDiesel)
        assertEquals(1, result.agreeingOctane)
        assertEquals("PSO effective December 08, 2026", result.effectiveDate)
        assertEquals(
            "Market: PSO + Shell + PetrolRateToday + HamariWeb",
            result.sourceSummary
        )
    }
}
