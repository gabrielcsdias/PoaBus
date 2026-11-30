package dev.poabus.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Cache das paradas de cada linha (`/stops/service/v2/{lineId}`), em duas camadas:
 * memória (sessão) e disco ([RouteStore], sobrevive a fechar o app).
 *
 * A lista de linhas de uma parada pode ter dezenas de entradas e cada uma exige
 * baixar o traçado inteiro. Como o traçado não muda durante a sessão, guardamos
 * as últimas [MAX_ENTRIES] linhas consultadas e descartamos a mais antiga.
 *
 * Ordem de busca: memória → [RouteStore] → rede. O que vem da rede é gravado
 * nas duas camadas.
 *
 * As paradas vêm NA ORDEM da linha, a mesma de `transitServiceStopSequence`
 * nos veículos (ver [arrivalsFor]).
 */
object RouteCache {
    private const val MAX_ENTRIES = 40

    private val cache = LinkedHashMap<String, List<LineStop>>()
    private val lock = Any()

    suspend fun stopsOf(api: CittaApi, lineId: String): List<LineStop> {
        synchronized(lock) { cache[lineId] }?.let { return it }

        // Disco é I/O: sai da main thread. Falha = cache vazio, segue para a rede.
        val stored = withContext(Dispatchers.IO) {
            runCatching { RouteStore.load(lineId) }.getOrNull()
        }
        if (stored != null) {
            put(lineId, stored)
            return stored
        }

        val stops = api.routeDetail(lineId).stops
        put(lineId, stops)
        if (stops.isNotEmpty()) {
            withContext(Dispatchers.IO) {
                runCatching { RouteStore.save(lineId, stops) }
            }
        }
        return stops
    }

    private fun put(lineId: String, stops: List<LineStop>) {
        synchronized(lock) {
            cache[lineId] = stops
            while (cache.size > MAX_ENTRIES) {
                val oldest = cache.keys.firstOrNull() ?: break
                cache.remove(oldest)
            }
        }
    }

    /** Limpa o cache (diagnóstico/testes). */
    fun clear() {
        synchronized(lock) { cache.clear() }
    }
}

/**
 * Chegada mais próxima de uma linha a uma parada, calculada a partir do GPS
 * real dos veículos (`/vehicles/service/{lineId}`) — não da grade horária que
 * `/prediction/stop` devolve em `totalTravelTimeUntilStopSeconds`.
 *
 * A parada alvo é localizada por id no array da linha; se o id não existir
 * (ex.: parada favorita salva com id antigo), cai para a coordenada mais próxima.
 */
suspend fun nearestArrival(api: CittaApi, lineId: String, stop: LineStop): Arrival? {
    if (lineId.isBlank()) return null

    // Veículos primeiro: linha sem GPS nenhum não precisa baixar o traçado inteiro.
    val vehicles = api.vehicles(lineId)
    if (vehicles.none { it.lastUpdate > 0 }) return null

    val stops = RouteCache.stopsOf(api, lineId)
    if (stops.isEmpty()) return null

    val byId = stops.indexOfFirst { it.id == stop.id }
    val index = if (byId >= 0) byId else nearestStopIndex(stop.location, stops)
    if (index !in stops.indices) return null

    return arrivalsFor(index, vehicles, stops).firstOrNull()
}
