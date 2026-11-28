package dev.poabus.data

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Looper
import androidx.core.content.ContextCompat
import dev.poabus.Config

object LocationHelper {

    val fallback = Point(Config.CENTER_LAT, Config.CENTER_LNG)

    fun hasPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    /** Última posição conhecida. Não abre GPS nem pede permissão — só lê o que já existe. */
    @SuppressLint("MissingPermission")
    fun lastKnown(context: Context): Point? {
        if (!hasPermission(context)) return null
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return null
        val providers = listOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.PASSIVE_PROVIDER,
        )
        return providers
            .mapNotNull { provider -> runCatching { manager.getLastKnownLocation(provider) }.getOrNull() }
            .maxByOrNull { it.time }
            ?.let { Point(it.latitude, it.longitude) }
    }

    /**
     * Passa a receber posições continuamente enquanto o app está em primeiro plano.
     *
     * Usa GPS e/ou NETWORK — só os que estiverem habilitados — com [minTimeMs] e
     * [minDistanceM] como filtro. O callback roda na main thread. Devolve a função
     * de cancelamento (`removeUpdates`); se não houver como registrar, devolve no-op.
     */
    @SuppressLint("MissingPermission")
    fun startUpdates(
        context: Context,
        minTimeMs: Long = 20_000L,
        minDistanceM: Float = 30f,
        onUpdate: (Point) -> Unit,
    ): () -> Unit {
        if (!hasPermission(context)) return {}
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return {}

        val providers = listOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
        ).filter { provider ->
            runCatching { manager.isProviderEnabled(provider) }.getOrDefault(false)
        }
        if (providers.isEmpty()) return {}

        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                onUpdate(Point(location.latitude, location.longitude))
            }

            override fun onProviderEnabled(provider: String) = Unit
            override fun onProviderDisabled(provider: String) = Unit

            @Deprecated("Deprecated in Java")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
        }

        var registered = false
        providers.forEach { provider ->
            val ok = runCatching {
                manager.requestLocationUpdates(
                    provider,
                    minTimeMs,
                    minDistanceM,
                    listener,
                    Looper.getMainLooper(),
                )
            }.isSuccess
            if (ok) registered = true
        }
        if (!registered) return {}

        // Um removeUpdates tira o mesmo listener de todos os providers.
        return { runCatching { manager.removeUpdates(listener) } }
    }

    /**
     * Pede uma posição nova ao sistema. Cai para a última conhecida se o provider falhar
     * ou estiver desligado. O callback pode vir na main thread.
     */
    @SuppressLint("MissingPermission")
    fun current(context: Context, onResult: (Point?) -> Unit) {
        if (!hasPermission(context)) {
            onResult(null)
            return
        }
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        if (manager == null) {
            onResult(lastKnown(context))
            return
        }

        val provider = when {
            runCatching { manager.isProviderEnabled(LocationManager.GPS_PROVIDER) }.getOrDefault(false) ->
                LocationManager.GPS_PROVIDER
            runCatching { manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER) }.getOrDefault(false) ->
                LocationManager.NETWORK_PROVIDER
            else -> null
        } ?: run {
            onResult(lastKnown(context))
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val ok = runCatching {
                manager.getCurrentLocation(provider, null, context.mainExecutor) { location ->
                    onResult(location?.let { Point(it.latitude, it.longitude) } ?: lastKnown(context))
                }
            }.isSuccess
            if (!ok) onResult(lastKnown(context))
            return
        }

        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                onResult(Point(location.latitude, location.longitude))
                runCatching { manager.removeUpdates(this) }
            }

            override fun onProviderEnabled(provider: String) = Unit
            override fun onProviderDisabled(provider: String) = Unit

            @Deprecated("Deprecated in Java")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
        }
        val ok = runCatching {
            manager.requestSingleUpdate(provider, listener, Looper.getMainLooper())
        }.isSuccess
        if (!ok) onResult(lastKnown(context))
    }
}
