package com.ophoto.core.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

/** GPS is opt-in: no provider is constructed or queried until a capture explicitly requests it. */
class CaptureLocationProvider(context: Context) {
    private val appContext = context.applicationContext

    @SuppressLint("MissingPermission")
    suspend fun currentLocationIfAllowed(): Location? {
        if (ContextCompat.checkSelfPermission(appContext, Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) return null
        return withTimeoutOrNull(8_000) {
            runCatching {
                val client = LocationServices.getFusedLocationProviderClient(appContext)
                val token = CancellationTokenSource()
                try {
                    client.getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, token.token).await()
                        ?: client.lastLocation.await()?.takeIf { System.currentTimeMillis() - it.time < 30 * 60 * 1000 }
                } finally {
                    token.cancel()
                }
            }.getOrNull()
        }
    }
}
