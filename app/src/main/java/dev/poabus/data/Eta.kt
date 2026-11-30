package dev.poabus.data

import kotlin.math.ceil

private const val DEFAULT_SPEED_MPS = 7.0   // ~25 km/h quando a velocidade reportada não é confiável
private const val MIN_SPEED_MPS = 4.0       // ~14 km/h, piso para não explodir o ETA no trânsito
private const val DWELL_SECONDS = 20.0      // parada em cada ponto intermediário

/** Velocidade efetiva usada no cálculo: descarta valores irreais e aplica o piso. */
private fun effectiveSpeedMps(reported: Double): Double =
    (if (reported in 2.5..20.0) reported else DEFAULT_SPEED_MPS).coerceAtLeast(MIN_SPEED_MPS)

/**
 * Progresso acumulado de um veículo ao longo das paradas a partir da parada em que ele está.
 *
 * `meters`/`seconds` só são válidos a partir de [seq]; os índices anteriores ficam em `NaN`.
 * O tempo cresce monotonicamente porque cada trecho soma distância/velocidade + dwell.
 */
private class StopProgress(
    val seq: Int,
    val meters: DoubleArray,
    val seconds: DoubleArray,
)

/**
 * Calcula o progresso do veículo parada a parada. Retorna `null` quando o veículo não
 * tem posição confiável ou o índice de parada dele está fora da lista.
 */
private fun progressAlongStops(vehicle: Vehicle, stops: List<LineStop>): StopProgress? {
    val seq = vehicle.transitServiceStopSequence
    if (seq !in stops.indices) return null
    if (vehicle.lastUpdate <= 0) return null
    if (vehicle.lat == 0.0 && vehicle.lng == 0.0) return null

    val speed = effectiveSpeedMps(vehicle.averageSpeed)
    val meters = DoubleArray(stops.size) { Double.NaN }
    val seconds = DoubleArray(stops.size) { Double.NaN }

    var m = distanceMeters(Point(vehicle.lat, vehicle.lng), stops[seq].location)
    for (i in seq until stops.size) {
        if (i > seq) {
            m += distanceMeters(stops[i - 1].location, stops[i].location)
        }
        meters[i] = m
        seconds[i] = m / speed + (i - seq) * DWELL_SECONDS
    }
    return StopProgress(seq, meters, seconds)
}

/**
 * Estima a chegada dos veículos a uma parada da linha.
 *
 * A API do Cittamobi não expõe previsão de chegada com tempo real (só grade horária),
 * então o cálculo é nosso: distância ao longo das paradas restantes dividida pela
 * velocidade média reportada pelo veículo.
 *
 * `transitServiceStopSequence` vem do endpoint de veículos e é o índice da parada
 * mais próxima dentro do array de `RouteDetail.stops`.
 */
fun arrivalsFor(
    targetStopIndex: Int,
    vehicles: List<Vehicle>,
    stops: List<LineStop>,
): List<Arrival> {
    if (stops.isEmpty() || targetStopIndex !in stops.indices) return emptyList()

    val now = System.currentTimeMillis()
    return vehicles.mapNotNull { vehicle ->
        val progress = progressAlongStops(vehicle, stops) ?: return@mapNotNull null
        // seq == 0 é válido: é o ônibus na primeira parada. O que invalida é não ter
        // posição reportada — antes o guard `seq <= 0` matava justamente esse caso.
        if (progress.seq > targetStopIndex) return@mapNotNull null

        val seconds = progress.seconds[targetStopIndex]
        if (seconds.isNaN()) return@mapNotNull null

        Arrival(
            vehicleLabel = vehicle.label,
            minutes = ceil(seconds / 60.0).toInt().coerceAtLeast(0),
            ageSeconds = vehicle.ageSeconds,
            distanceMeters = progress.meters[targetStopIndex],
            etaMs = now + (seconds * 1000).toLong(),
        )
    }.sortedBy { it.minutes }
}

/**
 * ETA (em minutos) do próximo veículo que ainda vai passar em cada parada da linha.
 *
 * A estimativa é acumulada por veículo ao longo do trajeto e cada parada recebe o
 * menor tempo entre os veículos que ainda não a passaram. Para a tela não exibir
 * saltos incoerentes (parada anterior mais longe que a seguinte), o resultado nunca
 * decresce em relação à última parada que tinha previsão: o tempo da parada seguinte
 * é, no mínimo, o tempo acumulado da parada anterior.
 *
 * Retorna `null` para paradas sem veículo a caminho.
 */
fun arrivalsForAllStops(
    vehicles: List<Vehicle>,
    stops: List<LineStop>,
): List<Int?> {
    if (stops.isEmpty()) return emptyList()

    val bestSeconds = arrayOfNulls<Double>(stops.size)

    vehicles.forEach { vehicle ->
        val progress = progressAlongStops(vehicle, stops) ?: return@forEach
        for (i in progress.seq until stops.size) {
            val seconds = progress.seconds[i]
            if (seconds.isNaN()) continue
            val current = bestSeconds[i]
            if (current == null || seconds < current) bestSeconds[i] = seconds
        }
    }

    val result = arrayOfNulls<Int>(stops.size)
    // Piso em segundos: garante que o ETA exibido não caia de uma parada para a seguinte.
    var floorSeconds = Double.NEGATIVE_INFINITY
    for (i in stops.indices) {
        val candidate = bestSeconds[i] ?: continue
        val seconds = maxOf(candidate, floorSeconds)
        result[i] = ceil(seconds / 60.0).toInt().coerceAtLeast(0)
        floorSeconds = seconds
    }
    return result.toList()
}

/** Índice da parada mais próxima de um ponto. */
fun nearestStopIndex(point: Point, stops: List<LineStop>): Int {
    var best = -1
    var bestDistance = Double.MAX_VALUE
    stops.forEachIndexed { index, stop ->
        val d = distanceMeters(point, stop.location)
        if (d < bestDistance) {
            bestDistance = d
            best = index
        }
    }
    return best
}
