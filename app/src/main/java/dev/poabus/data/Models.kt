package dev.poabus.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.math.ceil

@Serializable
data class SearchItem(
    val routeCode: String? = null,
    val routeMnemonic: String? = null,
    val serviceMnemonic: String? = null,
    val id: String,
    val activeVehicles: Int = 0,
    val scheduledVehicles: Int = 0,
    val hasRealTime: Boolean = false,
    val modal: Int = 0,
) {
    val title: String get() = routeCode ?: routeMnemonic ?: "?"
    val subtitle: String
        get() = listOfNotNull(routeMnemonic, serviceMnemonic)
            .distinct()
            .joinToString(" · ")
}

@Serializable
data class Point(val lat: Double, val lng: Double)

@Serializable
data class Vehicle(
    val id: String? = null,
    val prefix: String? = null,
    val plate: String? = null,
    val lat: Double = 0.0,
    val lng: Double = 0.0,
    val bearing: Int = 0,
    @SerialName("averageSpeed") val averageSpeed: Double = 0.0,
    val lastUpdate: Long = 0,
    val transitServiceStopSequence: Int = 0,
    val wheelchair: Boolean = false,
    val climatized: Boolean = false,
) {
    val label: String get() = prefix ?: plate ?: id ?: "?"
    val ageSeconds: Long
        get() = if (lastUpdate <= 0) Long.MAX_VALUE
        else ((System.currentTimeMillis() - lastUpdate) / 1000).coerceAtLeast(0)
}

@Serializable
data class LineStop(
    val id: String,
    val mnemonic: String? = null,
    val location: Point,
    val bearing: Int? = null,
    val kind: Int = 0,
)

@Serializable
data class RouteDetail(
    val polyline: String? = null,
    val stops: List<LineStop> = emptyList(),
)

/** Resultado de uma previsão calculada localmente. */
data class Arrival(
    val vehicleLabel: String,
    val minutes: Int,
    val ageSeconds: Long,
    val distanceMeters: Double,
    /**
     * Chegada absoluta (epoch ms). A tela recalcula os minutos a partir dela, então
     * o número cai sozinho entre uma atualização e outra — sem congelar em "4 min".
     */
    val etaMs: Long = 0L,
)

/** Subconjunto do veículo usado para saber se a linha tem rastreio agora. */
@Serializable
data class VehicleLite(
    val prefix: String? = null,
    val plate: String? = null,
    val lastUpdate: Long = 0,
    /** Segundos até esta parada; negativo quando o veículo já passou por ela. */
    val prediction: Int = 0,
    /** "MESSAGE" = previsão em tempo real; "SCHEDULE" = grade horária. */
    val type: String? = null,
)

@Serializable
data class StopService(
    val routeCode: String? = null,
    val routeMnemonic: String? = null,
    val serviceMnemonic: String? = null,
    // Em /prediction/stop o campo `id` vem null; o UUID está em serviceId.
    val id: String? = null,
    val serviceId: String? = null,
    val routeId: String? = null,
    val hasRealTime: Boolean = false,
    val activeVehicles: Int = 0,
    val totalTravelTimeUntilStopSeconds: Int? = null,
    val vehicles: List<VehicleLite> = emptyList(),
    val predictionType: String? = null,
) {
    val title: String get() = routeCode ?: routeMnemonic ?: "?"
    val subtitle: String
        get() = listOfNotNull(routeMnemonic, serviceMnemonic).distinct().joinToString(" · ")
    val lineId: String get() = serviceId ?: id ?: routeId.orEmpty()

    /** Só consideramos tempo real quando existe veículo com posição recente. */
    val hasTracking: Boolean
        get() = hasRealTime || vehicles.any { it.lastUpdate > 0 }

    /**
     * Chegadas em tempo real que a própria API calculou para esta parada
     * (`vehicles[]` com `type == "MESSAGE"`). É a mesma previsão que o app
     * oficial mostra; `prediction` vem em segundos e negativo se já passou.
     */
    fun realTimeArrivals(nowMs: Long = System.currentTimeMillis()): List<Arrival> =
        vehicles.asSequence()
            .filter { it.type == "MESSAGE" && it.prediction > 0 }
            .sortedBy { it.prediction }
            .map { vehicle ->
                Arrival(
                    vehicleLabel = vehicle.prefix ?: vehicle.plate ?: "?",
                    minutes = ceil(vehicle.prediction / 60.0).toInt(),
                    ageSeconds = if (vehicle.lastUpdate > 0) {
                        ((nowMs - vehicle.lastUpdate) / 1000).coerceAtLeast(0)
                    } else {
                        Long.MAX_VALUE
                    },
                    distanceMeters = 0.0,
                    etaMs = nowMs + vehicle.prediction * 1000L,
                )
            }
            .toList()
    /**
     * Percurso da origem até esta parada, em minutos. Não é ETA: sem GPS a chegada
     * sai de [scheduledArrivals] (partida programada + percurso).
     */
    val travelMinutes: Int?
        get() = totalTravelTimeUntilStopSeconds
            ?.takeIf { it > 0 }
            ?.let { ((it + 59) / 60) }
}

@Serializable
data class StopPredictions(
    val services: List<StopService> = emptyList(),
)

/**
 * Partida programada da origem, de `/prediction/service/departure/byDate`.
 * `departureTimestamp` é epoch ms.
 */
@Serializable
data class Departure(
    val departureTimestamp: Long = 0L,
)

/** Parada com a distância até o usuário, para a lista da home. */
data class NearbyStop(
    val stop: LineStop,
    val distanceMeters: Double,
)
