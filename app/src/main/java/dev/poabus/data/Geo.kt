package dev.poabus.data

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

private const val EARTH_RADIUS_M = 6_371_000.0

/** Distância em metros entre dois pontos (Haversine). */
fun distanceMeters(a: Point, b: Point): Double {
    val dLat = Math.toRadians(b.lat - a.lat)
    val dLng = Math.toRadians(b.lng - a.lng)
    val lat1 = Math.toRadians(a.lat)
    val lat2 = Math.toRadians(b.lat)
    val h = sin(dLat / 2) * sin(dLat / 2) +
        cos(lat1) * cos(lat2) * sin(dLng / 2) * sin(dLng / 2)
    return 2 * EARTH_RADIUS_M * atan2(sqrt(h), sqrt(1 - h))
}

/**
 * Decodifica polyline no formato do Google (precision 5), que é o que a API devolve
 * em `polyline` no endpoint /stops/service/v2.
 */
fun decodePolyline(encoded: String): List<Point> {
    if (encoded.isBlank()) return emptyList()
    val points = ArrayList<Point>(encoded.length / 4)
    var index = 0
    var lat = 0
    var lng = 0

    fun nextValue(): Int {
        var result = 0
        var shift = 0
        var b: Int
        do {
            b = encoded[index++].code - 63
            result = result or ((b and 0x1f) shl shift)
            shift += 5
        } while (b >= 0x20 && index < encoded.length)
        return if (result and 1 != 0) (result shr 1).inv() else result shr 1
    }

    while (index < encoded.length) {
        lat += nextValue()
        if (index >= encoded.length) break
        lng += nextValue()
        points.add(Point(lat / 1e5, lng / 1e5))
    }
    return points
}
