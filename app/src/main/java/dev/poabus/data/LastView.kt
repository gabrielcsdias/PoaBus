package dev.poabus.data

import android.content.Context

/**
 * Guarda a última posição que o app viu, para abrir nela quando não há GPS
 * disponível nem posição conhecida do sistema.
 */
object LastView {
    private const val FILE = "poabus_prefs"
    private const val KEY_LAT = "last_lat"
    private const val KEY_LNG = "last_lng"

    fun load(context: Context): Point? {
        val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        if (!prefs.contains(KEY_LAT) || !prefs.contains(KEY_LNG)) return null
        val lat = prefs.getFloat(KEY_LAT, Float.NaN).toDouble()
        val lng = prefs.getFloat(KEY_LNG, Float.NaN).toDouble()
        if (lat.isNaN() || lng.isNaN()) return null
        return Point(lat, lng)
    }

    fun save(context: Context, point: Point) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .edit()
            .putFloat(KEY_LAT, point.lat.toFloat())
            .putFloat(KEY_LNG, point.lng.toFloat())
            .apply()
    }
}
