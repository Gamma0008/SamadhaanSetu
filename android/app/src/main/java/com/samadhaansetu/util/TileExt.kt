package com.samadhaansetu.util

import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.tan
import kotlin.math.PI
import kotlin.math.cos

/**
 * Slippy-map tile math (same z13 convention as the web cards).
 * Verified: Gumla (lon 84.54) -> x 6019..6020 at z13, matching tile logs.
 */
fun lon2tile(lon: Double, z: Int = 13): Int =
    floor((lon + 180.0) / 360.0 * (1 shl z)).toInt()

fun lat2tile(lat: Double, z: Int = 13): Int {
    val latRad = lat * PI / 180.0
    return floor(
        (1.0 - ln(tan(latRad) + 1.0 / cos(latRad)) / PI) / 2.0 * (1 shl z),
    ).toInt()
}

/** Direct tile URL (never staticmap: that host is dead, see web Step 13.2). */
fun tileUrl(lat: Double, lon: Double, z: Int = 13): String =
    "https://tile.openstreetmap.org/$z/${lon2tile(lon, z)}/${lat2tile(lat, z)}.png"
