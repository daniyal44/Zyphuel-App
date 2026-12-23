package com.example

import com.example.ui.FuelPriceProvenance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FuelPriceProvenanceTest {

    @Test
    fun testSourceStartingWithMarket_isConsensus() {
        val p = FuelPriceProvenance(source = "Market: PSO + Shell + PetrolRateToday + HamariWeb", effectiveDate = "2026-12-08", isLive = true)
        assertTrue(p.isMarketConsensus)
        assertEquals(4, p.publishers.size)
    }

    @Test
    fun testSourceNotStartingWithMarket_isNotConsensus() {
        val p = FuelPriceProvenance(source = "Website: zyphuel.netlify.app/order", effectiveDate = null, isLive = true)
        assertTrue(!p.isMarketConsensus)
        assertEquals(0, p.publishers.size)
    }

    @Test
    fun testSourceStartingWithMarketButEmptyPublisherList_returnsEmpty() {
        val p = FuelPriceProvenance(source = "Market:  ", effectiveDate = null, isLive = true)
        assertTrue(p.isMarketConsensus)
        assertEquals(0, p.publishers.size)
    }

    @Test
    fun testPublishersJoined_withSeparator() {
        val p = FuelPriceProvenance(source = "Market: PSO + Shell", effectiveDate = "2026-12-08", isLive = true)
        assertEquals("PSO  •  Shell", p.publishers.joinToString("  •  "))
    }

    @Test
    fun testSourceParses5Publishers() {
        val p = FuelPriceProvenance(source = "Market: PSO + Shell + APL + PetrolRateToday + HamariWeb", effectiveDate = "PSO effective December 08, 2026", isLive = true)
        assertEquals(5, p.publishers.size)
        assertEquals("PSO", p.publishers[0])
        assertEquals("HamariWeb", p.publishers.last())
    }

    @Test
    fun testEffectiveDatePreserved() {
        val p = FuelPriceProvenance(source = "Market: PSO", effectiveDate = "2026-12-08", isLive = true)
        assertEquals("2026-12-08", p.effectiveDate)
    }

    @Test
    fun testNullEffectiveDatePreserved() {
        val p = FuelPriceProvenance(source = "Market: PSO", effectiveDate = null, isLive = true)
        assertEquals(null, p.effectiveDate)
    }

    @Test
    fun testManualAdminOverride_sourceNotConsensus() {
        val p = FuelPriceProvenance(source = "Manual admin override", effectiveDate = null, isLive = true)
        assertTrue(!p.isMarketConsensus)
        assertEquals(0, p.publishers.size)
    }

    @Test
    fun testOfflineCache_sourceNotConsensus() {
        val p = FuelPriceProvenance(source = "Device cache", effectiveDate = null, isLive = false)
        assertTrue(!p.isMarketConsensus)
        assertEquals(0, p.publishers.size)
    }

    @Test
    fun testSinglePublisher_sourceNotConsensusForPetrolDiesel() {
        val p = FuelPriceProvenance(source = "PSO", effectiveDate = null, isLive = true)
        assertTrue(!p.isMarketConsensus)
        // Single non-market sources are shown via the "Source:" line, not the publisher list.
        assertEquals(0, p.publishers.size)
    }
}
