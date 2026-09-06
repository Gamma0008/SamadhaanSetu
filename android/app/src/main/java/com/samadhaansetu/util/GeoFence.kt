package com.samadhaansetu.util

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** 500m geo fence shared by milestone proofs and citizen confirms. */
const val FENCE_M = 500.0

/** Haversine distance in meters (client pre-check; the server re-measures). */
fun haversineM(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val r = 6_371_000.0
    val dLat = Math.toRadians(lat2 - lat1)
    val dLon = Math.toRadians(lon2 - lon1)
    val a = sin(dLat / 2).pow(2) +
        cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
        sin(dLon / 2).pow(2)
    return 2 * r * asin(sqrt(a))
}

fun insideFence(
    proofLat: Double,
    proofLon: Double,
    siteLat: Double,
    siteLon: Double,
    fenceM: Double = FENCE_M,
): Boolean = haversineM(proofLat, proofLon, siteLat, siteLon) <= fenceM
