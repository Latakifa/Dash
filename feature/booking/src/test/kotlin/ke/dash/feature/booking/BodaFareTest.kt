package ke.dash.feature.booking

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BodaFareTest {
    @Test fun shortTripsPayTheMinimum() {
        // 50 + 25×0.8 + 2×3 = 76 → minimum 100
        assertEquals(100, BodaFare.quoteKes(distanceMeters = 800, durationSeconds = 180))
    }

    @Test fun murangaToKenol() {
        // Local OSRM: 33.3 km, 34 min → 50 + 832.5 + 68 = 950.5 → 950
        assertEquals(950, BodaFare.quoteKes(distanceMeters = 33_300, durationSeconds = 34 * 60))
    }

    @Test fun roundsToNearestTen() {
        // 50 + 25×3 + 2×10 = 145 → 150 (half rounds up)
        assertEquals(150, BodaFare.quoteKes(distanceMeters = 3_000, durationSeconds = 600))
    }

    @Test fun limitIsByRoadDistance() {
        assertFalse(BodaFare.isTooFar(33_300))
        assertFalse(BodaFare.isTooFar(40_000))
        assertTrue(BodaFare.isTooFar(40_001))
        assertTrue(BodaFare.isTooFar(78_000)) // Murang'a → Nairobi
    }

    @Test fun etaRoundsUpToWholeMinutes() {
        assertEquals(1, BodaFare.etaMinutes(0))
        assertEquals(1, BodaFare.etaMinutes(60))
        assertEquals(2, BodaFare.etaMinutes(61))
    }
}
