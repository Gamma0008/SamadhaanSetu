package com.samadhaansetu

import com.samadhaansetu.util.FENCE_M
import com.samadhaansetu.util.haversineM
import com.samadhaansetu.util.insideFence
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Client fence pre-check mirrors the server 500m rule. */
class GeoFenceTest {

    // ~10m from the Gumla site: proof must pass.
    @Test
    fun ten_meters_is_inside() {
        val d = haversineM(23.0401, 84.5401, 23.04, 84.54)
        assertTrue("10m proof measures ${d}m", d < 100)
        assertTrue(insideFence(23.0401, 84.5401, 23.04, 84.54))
    }

    // Dhanbad, 200km+ away: proof must fail with 422.
    @Test
    fun hundred_twenty_km_is_outside() {
        val d = haversineM(23.79, 86.43, 23.04, 84.54)
        assertTrue("Dhanbad measures ${d}m", d > 120_000)
        assertFalse(insideFence(23.79, 86.43, 23.04, 84.54))
    }

    @Test
    fun fence_constant_matches_server() {
        assertTrue(FENCE_M == 500.0)
    }
}
