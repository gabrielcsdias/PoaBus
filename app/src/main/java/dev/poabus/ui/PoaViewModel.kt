package dev.poabus.ui

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.poabus.Config
import dev.poabus.data.Arrival
import dev.poabus.data.CittaApi
import dev.poabus.data.FavLine
import dev.poabus.data.FavStop
import dev.poabus.data.Favorites
import dev.poabus.data.LineStop
import dev.poabus.data.LocationHelper
import dev.poabus.data.NearbyStop
import dev.poabus.data.Point
import dev.poabus.data.RouteDetail
import dev.poabus.data.SearchItem
import dev.poabus.data.StopService
import dev.poabus.data.Vehicle
import dev.poabus.data.arrivalsFor
import dev.poabus.data.arrivalsForAllStops
import dev.poabus.data.decodePolyline
import dev.poabus.data.distanceMeters
import dev.poabus.data.nearestArrival
import dev.poabus.data.nearestStopIndex
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** Quantas linhas da parada recebem cálculo de ETA por GPS ao abrir o painel. */
private const val MAX_LIVE_LINES = 10

/** Requests simultâneos ao buscar veículos das linhas da parada. */
private const val LIVE_ETA_CONCURRENCY = 4

data class LineRef(
    val id: String,
    val title: String,
    val subtitle: String,
)

class PoaViewModel(
    private val api: CittaApi = CittaApi(),
) : ViewModel() {

    // ---------- mapa inicial ----------

    var homeCenter by mutableStateOf(LocationHelper.fallback)
        private set

    var centerToken by mutableStateOf(0)
        private set

    /** Última posição conhecida do usuário, para o ponto azul no mapa. */
    var userLocation by mutableStateOf<Point?>(null)
        private set

    fun updateUserLocation(point: Point?) {
        userLocation = point
    }

    private var rawStops by mutableStateOf<List<LineStop>>(emptyList())

    /**
     * Paradas da viewport com distância SEMPRE a partir de você (não do centro do mapa).
     * Derivado na leitura, então atualiza sozinho quando o GPS melhora.
     */
    val nearbyStops: List<NearbyStop>
        get() {
            val from = userLocation ?: homeCenter
            return rawStops
                .map { NearbyStop(it, distanceMeters(from, it.location)) }
                .sortedBy { it.distanceMeters }
        }

    var loadingStops by mutableStateOf(false)
        private set

    var stopsHint by mutableStateOf<String?>(null)
        private set

    var sheetStop by mutableStateOf<LineStop?>(null)
        private set

    // ---------- favoritos ----------

    var favoriteStops by mutableStateOf<List<FavStop>>(emptyList())
        private set

    var favoriteLines by mutableStateOf<List<FavLine>>(emptyList())
        private set

    fun loadFavorites(context: Context) {
        favoriteStops = Favorites.stops(context)
        favoriteLines = Favorites.lines(context)
    }

    fun toggleFavoriteStop(context: Context, stop: LineStop) {
        Favorites.toggleStop(
            context,
            FavStop(
                id = stop.id,
                name = stop.mnemonic.orEmpty(),
                lat = stop.location.lat,
                lng = stop.location.lng,
            ),
        )
        favoriteStops = Favorites.stops(context)
    }

    fun toggleFavoriteLine(context: Context, line: LineRef) {
        Favorites.toggleLine(context, FavLine(line.id, line.title, line.subtitle))
        favoriteLines = Favorites.lines(context)
    }

    val isCurrentStopFavorite: Boolean
        get() = sheetStop?.let { stop -> favoriteStops.any { it.id == stop.id } } ?: false

    var stopServices by mutableStateOf<List<StopService>>(emptyList())
        private set

    /**
     * ETA por GPS de cada linha da parada aberta, chave = `lineId`.
     *
     * Só é calculado ao abrir o painel (não no polling de 15 s): cada linha
     * custa um `/vehicles/service/{id}` mais as paradas da linha.
     */
    var liveEtas by mutableStateOf<Map<String, Arrival>>(emptyMap())
        private set

    var loadingServices by mutableStateOf(false)
        private set

    var servicesError by mutableStateOf<String?>(null)
        private set

    private var viewportJob: Job? = null
    private var servicesJob: Job? = null
    private var liveEtasJob: Job? = null
    private var lastViewportKey: String? = null

    // ---------- busca ----------

    var searchOpen by mutableStateOf(false)
        private set

    var settingsOpen by mutableStateOf(false)
        private set

    var favoritesOpen by mutableStateOf(false)
        private set

    /** Linha + parada da tela de chegadas (tocar numa linha dentro de uma parada). */
    var arrivalsService by mutableStateOf<StopService?>(null)
        private set
    var arrivalsStop by mutableStateOf<LineStop?>(null)
        private set

    var query by mutableStateOf("")
        private set

    var results by mutableStateOf<List<SearchItem>>(emptyList())
        private set

    var searching by mutableStateOf(false)
        private set

    var searchError by mutableStateOf<String?>(null)
        private set

    // ---------- linha ----------

    var selected by mutableStateOf<LineRef?>(null)
        private set

    var detail by mutableStateOf<RouteDetail?>(null)
        private set

    var path by mutableStateOf<List<Point>>(emptyList())
        private set

    var vehicles by mutableStateOf<List<Vehicle>>(emptyList())
        private set

    var targetStopIndex by mutableStateOf(-1)
        private set

    var loadingLine by mutableStateOf(false)
        private set

    var lastRefreshAt by mutableStateOf(0L)
        private set

    var lineError by mutableStateOf<String?>(null)
        private set

    private var pollJob: Job? = null

    val stops: List<LineStop> get() = detail?.stops.orEmpty()

    /** ETAs de todas as paradas de uma vez, consistentes entre paradas vizinhas. */
    fun etasForAllStops(): List<Int?> = arrivalsForAllStops(vehicles, stops)

    fun etaFor(index: Int): Int? =
        arrivalsFor(index, vehicles, stops).firstOrNull()?.minutes

    // ---------- mapa ----------

    fun centerOn(point: Point, zoomIn: Boolean = true) {
        homeCenter = point
        if (zoomIn) centerToken++
    }

    /** Carrega as paradas da viewport atual. Ignora caixas maiores que o limite da API. */
    fun loadViewport(sw: Point, ne: Point) {
        val center = Point((sw.lat + ne.lat) / 2, (sw.lng + ne.lng) / 2)
        var spanLat = kotlin.math.abs(ne.lat - sw.lat)
        var spanLng = kotlin.math.abs(ne.lng - sw.lng)

        // Clampa a caixa na área máxima aceita, mantendo a proporção e o centro.
        val area = spanLat * spanLng
        if (area > CittaApi.MAX_VIEWPORT_AREA && area > 0) {
            val k = kotlin.math.sqrt(CittaApi.MAX_VIEWPORT_AREA / area)
            spanLat *= k
            spanLng *= k
        }
        val halfLat = spanLat / 2
        val halfLng = spanLng / 2
        val querySw = Point(center.lat - halfLat, center.lng - halfLng)
        val queryNe = Point(center.lat + halfLat, center.lng + halfLng)

        val key = "%.4f,%.4f,%.4f,%.4f".format(querySw.lat, querySw.lng, queryNe.lat, queryNe.lng)
        if (key == lastViewportKey) return
        lastViewportKey = key
        viewportJob?.cancel()
        viewportJob = viewModelScope.launch {
            loadingStops = true
            runCatching { api.stopsInViewport(querySw, queryNe) }
                .onSuccess { stops ->
                    rawStops = stops
                    stopsHint = if (stops.isEmpty()) "Nenhuma parada nesta área" else null
                }
                .onFailure { stopsHint = it.message ?: "Falha ao carregar paradas" }
            loadingStops = false
        }
    }

    fun tapStop(stop: LineStop) {
        sheetStop = stop
        servicesError = null
        stopServices = emptyList()
        liveEtas = emptyMap()
        liveEtasJob?.cancel()
        servicesJob?.cancel()
        servicesJob = viewModelScope.launch {
            loadingServices = true
            runCatching { api.stopPredictions(stop.id) }
                .onSuccess { predictions ->
                    stopServices = predictions.services.sortedBy { s -> s.minutes ?: Int.MAX_VALUE }
                    startLiveEtas(stop, predictions.services)
                }
                .onFailure { servicesError = it.message ?: "Falha ao carregar as linhas" }
            loadingServices = false
        }
    }

    /**
     * Calcula em paralelo (máx. [LIVE_ETA_CONCURRENCY] requests) a chegada real
     * das [MAX_LIVE_LINES] linhas mais próximas pela grade. Cada linha atualiza
     * `liveEtas` sozinha; falha de uma não derruba as outras.
     */
    private fun startLiveEtas(stop: LineStop, services: List<StopService>) {
        val lines = services
            .filter { it.lineId.isNotBlank() }
            .sortedBy { it.minutes ?: Int.MAX_VALUE }
            .distinctBy { it.lineId }
            .take(MAX_LIVE_LINES)
        if (lines.isEmpty()) return

        liveEtasJob?.cancel()
        liveEtasJob = viewModelScope.launch {
            val semaphore = Semaphore(LIVE_ETA_CONCURRENCY)
            coroutineScope {
                lines.forEach { service ->
                    launch {
                        val arrival = semaphore.withPermit {
                            runCatching { nearestArrival(api, service.lineId, stop) }.getOrNull()
                        }
                        if (arrival != null) {
                            liveEtas = liveEtas + (service.lineId to arrival)
                        }
                    }
                }
            }
        }
    }

    fun closeStopSheet() {
        servicesJob?.cancel()
        liveEtasJob?.cancel()
        sheetStop = null
        stopServices = emptyList()
        servicesError = null
        liveEtas = emptyMap()
    }

    // ---------- busca ----------

    fun openSearch() {
        searchOpen = true
    }

    fun closeSearch() {
        searchOpen = false
    }

    fun openArrivals(service: StopService, stop: LineStop) {
        arrivalsService = service
        arrivalsStop = stop
    }

    fun closeArrivals() {
        arrivalsService = null
        arrivalsStop = null
    }

    fun openFavorites() {
        favoritesOpen = true
    }

    fun closeFavorites() {
        favoritesOpen = false
    }

    fun openSettings() {
        settingsOpen = true
    }

    fun closeSettings() {
        settingsOpen = false
    }

    /** true quando o Voltar do Android tem para onde voltar dentro do app. */
    val canGoBack: Boolean
        get() = settingsOpen || favoritesOpen || arrivalsService != null ||
            selected != null || searchOpen || sheetStop != null

    /** Executa um nível de volta. Retorna false quando já está na home. */
    fun goBack(): Boolean = when {
        favoritesOpen -> { favoritesOpen = false; true }
        settingsOpen -> { settingsOpen = false; true }
        arrivalsService != null -> { closeArrivals(); true }
        selected != null -> { backFromLine(); true }
        searchOpen -> { searchOpen = false; true }
        sheetStop != null -> { closeStopSheet(); true }
        else -> false
    }

    fun onQueryChange(value: String) {
        query = value
    }

    fun search() {
        val term = query.trim()
        if (term.isEmpty()) return
        searching = true
        searchError = null
        val at = homeCenter
        viewModelScope.launch {
            runCatching { api.search(term, at.lat, at.lng) }
                .onSuccess {
                    results = it
                    if (it.isEmpty()) searchError = "Nenhuma linha encontrada para \"$term\"."
                }
                .onFailure {
                    searchError = it.message ?: "Falha na busca"
                    results = emptyList()
                }
            searching = false
        }
    }

    // ---------- linha ----------

    fun openLine(item: SearchItem) {
        openLine(LineRef(item.id, item.title, item.subtitle))
    }

    fun openLine(service: StopService) {
        openLine(LineRef(service.lineId, service.title, service.subtitle))
    }

    fun openLine(ref: LineRef) {
        selected = ref
        searchOpen = false
        detail = null
        vehicles = emptyList()
        path = emptyList()
        targetStopIndex = -1
        loadingLine = true
        lineError = null
        pollJob?.cancel()

        viewModelScope.launch {
            runCatching { api.routeDetail(ref.id) }
                .onSuccess { route ->
                    detail = route
                    path = decodePolyline(route.polyline.orEmpty())
                    targetStopIndex = nearestStopIndex(homeCenter, route.stops)
                    if (route.stops.isEmpty()) lineError = "Linha sem traçado disponível."
                }
                .onFailure { lineError = it.message ?: "Falha ao carregar a linha" }
            loadingLine = false
            refreshLine()
            startPolling()
        }
    }

    fun selectStop(index: Int) {
        targetStopIndex = index
    }

    fun refreshLine() {
        val ref = selected ?: return
        viewModelScope.launch {
            runCatching { api.vehicles(ref.id) }
                .onSuccess {
                    vehicles = it
                    lastRefreshAt = System.currentTimeMillis()
                }
                .onFailure { lineError = it.message ?: "Falha ao atualizar posições" }
        }
    }

    fun backFromLine() {
        pollJob?.cancel()
        selected = null
        detail = null
        vehicles = emptyList()
        path = emptyList()
        targetStopIndex = -1
    }

    private fun startPolling() {
        pollJob?.cancel()
        pollJob = viewModelScope.launch {
            while (isActive) {
                delay(Config.REFRESH_MS)
                val ref = selected ?: break
                runCatching { api.vehicles(ref.id) }
                    .onSuccess {
                        vehicles = it
                        lastRefreshAt = System.currentTimeMillis()
                    }
            }
        }
    }

    override fun onCleared() {
        pollJob?.cancel()
        viewportJob?.cancel()
        servicesJob?.cancel()
        liveEtasJob?.cancel()
        super.onCleared()
    }
}
