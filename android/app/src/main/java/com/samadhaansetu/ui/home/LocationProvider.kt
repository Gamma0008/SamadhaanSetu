package com.samadhaansetu.ui.home

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import com.google.android.gms.location.CurrentLocationRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.tasks.CancellationTokenSource
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

/** Last-known GPS, null when unavailable (fresh emulator, denied permission). */
interface LocationProvider {
    suspend fun lastLocation(): Pair<Double, Double>?
}

@Singleton
class FusedLocationProvider @Inject constructor(
    @ApplicationContext private val context: Context,
) : LocationProvider {
    @SuppressLint("MissingPermission") // checked at the call site before use
    override suspend fun lastLocation(): Pair<Double, Double>? {
        val client = LocationServices.getFusedLocationProviderClient(context)
        suspend fun awaitLast(): Pair<Double, Double>? =
            suspendCancellableCoroutine { cont ->
                try {
                    client.lastLocation
                        .addOnSuccessListener { loc ->
                            cont.resume(if (loc == null) null else loc.latitude to loc.longitude)
                        }
                        .addOnFailureListener { cont.resume(null) }
                } catch (e: SecurityException) {
                    cont.resume(null)
                }
            }
        awaitLast()?.let { return it }
        awaitFresh()?.let { return it }
        // GMS stays empty on some images (geo fix only feeds the platform
        // GPS provider): ask LocationManager directly, 20 s cap.
        return awaitGps()
    }

    private suspend fun awaitFresh(): Pair<Double, Double>? {
        val client = LocationServices.getFusedLocationProviderClient(context)
        return suspendCancellableCoroutine { cont ->
            try {
                val source = CancellationTokenSource()
                cont.invokeOnCancellation { source.cancel() }
                client.getCurrentLocation(
                    CurrentLocationRequest.Builder().setDurationMillis(10_000).build(),
                    source.token,
                )
                    .addOnSuccessListener { loc ->
                        cont.resume(if (loc == null) null else loc.latitude to loc.longitude)
                    }
                    .addOnFailureListener { cont.resume(null) }
            } catch (e: SecurityException) {
                cont.resume(null)
            }
        }
    }

    private suspend fun awaitGps(): Pair<Double, Double>? =
        suspendCancellableCoroutine { cont ->
            fun done(v: Pair<Double, Double>?) {
                if (cont.isActive) cont.resume(v)
            }
            try {
                val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
                if (!lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                    done(null)
                    return@suspendCancellableCoroutine
                }
                val listener = object : LocationListener {
                    override fun onLocationChanged(loc: Location) {
                        lm.removeUpdates(this)
                        done(loc.latitude to loc.longitude)
                    }

                    override fun onProviderEnabled(provider: String) {}
                    override fun onProviderDisabled(provider: String) {}
                    @Deprecated("deprecated")
                    override fun onStatusChanged(p: String?, s: Int, e: Bundle?) {}
                }
                lm.requestSingleUpdate(
                    LocationManager.GPS_PROVIDER, listener, Looper.getMainLooper(),
                )
                Handler(Looper.getMainLooper()).postDelayed({ done(null) }, 20_000)
                cont.invokeOnCancellation { lm.removeUpdates(listener) }
            } catch (e: SecurityException) {
                done(null)
            }
        }
}
