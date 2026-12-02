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
import dev.poabus.data.MIN_FUTURE_DEPARTURES
import dev.poabus.data.NearbyStop
import dev.poabus.data.Point
import dev.poabus.data.RouteDetail
import dev.poabus.data.ScheduledArrival
import dev.poabus.data.SearchItem
import dev.poabus.data.StopService
import dev.poabus.data.Vehicle
import dev.poabus.data.arrivalsFor
import dev.poabus.data.arrivalsForAllStops
import dev.poabus.data.decodePolyline
import dev.poabus.data.distanceMeters
import dev.poabus.data.etaMinutes
import dev.poabus.data.isoDateDaysFromToday
import dev.poabus.data.matches
import dev.poabus.data.nearestArrival
import dev.poabus.data.nearestStopIndex
import dev.poabus.data.scheduledArrivals
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** Requests simultâneos ao buscar veículos e grades das linhas da parada. */
private const val ETA_CONCURRENCY = 4

/** De quanto em quanto tempo a parada aberta atualiza os ETAs sozinha. */
internal const val STOP_REFRESH_MS = 15_000L

/** Intervalo mínimo entre dois refreshes de "voltou ao app". */
private const val RESUME_REFRESH_MIN_MS = 5_000L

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

    /** Incrementa a cada parada aberta, para a lista de linhas sempre começar no topo. */
    var stopVisit by mutableStateOf(0)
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

    /**
     * Favorito casa pelo código da linha ("343"), não pelo `serviceId`: a mesma
     * linha em outra parada/direção tem outro id e precisa continuar marcada.
     */
    fun isFavoriteLine(id: String, code: String): Boolean =
        favoriteLines.any { it.matches(id, code) }

    fun isFavoriteLine(line: LineRef): Boolean = isFavoriteLine(line.id, line.title)

    val isCurrentStopFavorite: Boolean
        get() = sheetStop?.let { stop -> favoriteStops.any { it.id == stop.id } } ?: false

    var stopServices by mutableStateOf<List<StopService>>(emptyList())
        private set

    /** Quando a parada aberta foi atualizada pela última vez (0 = ainda não). */
    var stopRefreshAt by mutableStateOf(0L)
        private set

    /** Indicador do pull-to-refresh da parada (linha ou painel da linha). */
    var refreshingStop by mutableStateOf(false)
        private set

    /** Indicador do pull-to-refresh da tela da linha. */
    var refreshingLine by mutableStateOf(false)
        private set

    /**
     * Chegadas em tempo real de cada linha da parada aberta, chave = `lineId`.
     *
     * A fonte principal é a previsão da própria API (`/prediction/stop`, campo
     * `prediction` dos veículos `MESSAGE`) — a mesma que o app oficial mostra.
     * Linha sem previsão da API cai para o cálculo local (`/vehicles/service`).
     */
    var liveEtas by mutableStateOf<Map<String, List<Arrival>>>(emptyMap())
        private set

    /** Linhas cujo ETA veio do cálculo local (não da API); o polling as reconsulta. */
    private val localLiveLines = mutableSetOf<String>()

    /** Todas as chegadas em tempo real de uma linha (a primeira é a próxima). */
    fun liveArrivals(lineId: String): List<Arrival> = liveEtas[lineId].orEmpty()

    /**
     * Chegadas pela grade horária de cada linha da parada aberta, chave = `lineId`.
     *
     * É a mesma fonte usada pelo painel da linha: partida programada + percurso.
     * Fica no ViewModel para a lista e o painel mostrarem o mesmo número.
     */
    var scheduledEtas by mutableStateOf<Map<String, List<ScheduledArrival>>>(emptyMap())
        private set

    var loadingServices by mutableStateOf(false)
        private set

    var servicesError by mutableStateOf<String?>(null)
        private set

    private var viewportJob: Job? = null
    private var servicesJob: Job? = null
    private var liveEtasJob: Job? = null
    private var scheduledEtasJob: Job? = null
    private var stopPollJob: Job? = null
    private var lastViewportKey: String? = null
    private var lastQueryBox: Pair<Point, Point>? = null

    /** Evita refresh duplicado quando o app volta ao primeiro plano em sequência. */
    private var lastResumeRefreshMs = System.currentTimeMillis()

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
        lastQueryBox = querySw to queryNe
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
        // Tocar em outra parada no mapa abandona o painel da linha anterior.
        arrivalsService = null
        arrivalsStop = null
        sheetStop = stop
        stopVisit++
        servicesError = null
        stopServices = emptyList()
        stopRefreshAt = 0L
        liveEtas = emptyMap()
        localLiveLines.clear()
        scheduledEtas = emptyMap()
        liveEtasJob?.cancel()
        scheduledEtasJob?.cancel()
        stopPollJob?.cancel()
        servicesJob?.cancel()
        servicesJob = viewModelScope.launch {
            loadingServices = true
            runCatching { api.stopPredictions(stop.id) }
                .onSuccess { predictions ->
                    stopServices = predictions.services.sortedBy { s -> s.travelMinutes ?: Int.MAX_VALUE }
                    stopRefreshAt = System.currentTimeMillis()
                    // A API já dá a previsão de chegada por veículo; usar a dela deixa
                    // o número igual ao do app oficial. Só quem ficou sem previsão cai
                    // no cálculo local (que custa um /vehicles/service por linha).
                    seedLiveEtasFromApi(predictions.services)
                    val missing = predictions.services.filter { it.lineId !in liveEtas }
                    val limiter = Semaphore(ETA_CONCURRENCY)
                    startLiveEtas(stop, missing, limiter)
                    startScheduledEtas(predictions.services, limiter)
                    startStopPolling(stop)
                }
                .onFailure { servicesError = it.message ?: "Falha ao carregar as linhas" }
            loadingServices = false
        }
    }

    /** Usa a previsão da própria API (`prediction` dos veículos MESSAGE). */
    private fun seedLiveEtasFromApi(services: List<StopService>) {
        val fromApi = services.mapNotNull { service ->
            val arrivals = service.realTimeArrivals()
            if (arrivals.isEmpty()) null else service.lineId to arrivals
        }.toMap()
        if (fromApi.isEmpty()) return
        liveEtas = liveEtas + fromApi
        localLiveLines.removeAll(fromApi.keys)
    }

    /**
     * Cálculo local de chegada por GPS, usado só nas linhas em que a API não deu
     * previsão (`MESSAGE`). Cada linha custa um `/vehicles/service/{id}`; o
     * traçado vem do [RouteCache].
     */
    private fun startLiveEtas(
        stop: LineStop,
        services: List<StopService>,
        limiter: Semaphore = Semaphore(ETA_CONCURRENCY),
    ) {
        val lines = services
            .filter { it.lineId.isNotBlank() }
            .sortedBy { it.travelMinutes ?: Int.MAX_VALUE }
            .distinctBy { it.lineId }
        if (lines.isEmpty()) return

        liveEtasJob?.cancel()
        liveEtasJob = viewModelScope.launch {
            coroutineScope {
                lines.forEach { service ->
                    launch {
                        val result = limiter.withPermit {
                            runCatching { nearestArrival(api, service.lineId, stop) }
                        }
                        val arrival = result.getOrNull()
                        if (arrival != null) {
                            liveEtas = liveEtas + (service.lineId to listOf(arrival))
                            localLiveLines += service.lineId
                        } else if (result.isSuccess) {
                            liveEtas = liveEtas - service.lineId
                            localLiveLines -= service.lineId
                        }
                    }
                }
            }
        }
    }

    /**
     * Busca a grade de cada linha da parada e guarda as próximas chegadas
     * (partida + percurso). É a mesma conta do painel da linha.
     */
    private fun startScheduledEtas(
        services: List<StopService>,
        limiter: Semaphore = Semaphore(ETA_CONCURRENCY),
    ) {
        val lines = services
            .filter { it.lineId.isNotBlank() }
            .distinctBy { it.lineId }
        if (lines.isEmpty()) return

        scheduledEtasJob?.cancel()
        scheduledEtasJob = viewModelScope.launch {
            coroutineScope {
                lines.forEach { service ->
                    launch {
                        val arrivals = limiter.withPermit { fetchScheduledEtas(service) }
                        if (arrivals.isNotEmpty()) {
                            scheduledEtas = scheduledEtas + (service.lineId to arrivals)
                        }
                    }
                }
            }
        }
    }

    /** Rebusca só uma linha (ao abrir o painel, que mostra mais de uma chegada). */
    private fun refreshScheduledEtas(service: StopService) {
        if (service.lineId.isBlank()) return
        viewModelScope.launch {
            val arrivals = fetchScheduledEtas(service)
            if (arrivals.isNotEmpty()) {
                scheduledEtas = scheduledEtas + (service.lineId to arrivals)
            }
        }
    }

    private suspend fun fetchScheduledEtas(service: StopService): List<ScheduledArrival> = try {
        val now = System.currentTimeMillis()
        val travel = service.totalTravelTimeUntilStopSeconds
        val today = api.departuresByDate(service.lineId)
            .map { it.departureTimestamp }
        val arrivals = scheduledArrivals(today, travel, dayOffset = 0, nowMs = now)
        // À noite a grade de hoje já acabou: amanhã entra como continuação rotulada.
        if (arrivals.size < MIN_FUTURE_DEPARTURES) {
            val tomorrow = api.departuresByDate(service.lineId, isoDateDaysFromToday(1))
                .map { it.departureTimestamp }
            arrivals + scheduledArrivals(tomorrow, travel, dayOffset = 1, nowMs = now)
        } else {
            arrivals
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        emptyList()
    }

    /**
     * Mantém a lista da parada viva enquanto o sheet está aberto.
     *
     * A cada [STOP_REFRESH_MS] refaz **um** request (`/prediction/stop`) e atualiza
     * as chegadas em tempo real com a previsão da própria API. As linhas que a API
     * não cobre são recalculadas localmente a cada 4 ciclos (~1 min), com o mesmo
     * semáforo — antes eram 37 `/vehicles/service` a cada 15 s.
     */
    private fun startStopPolling(stop: LineStop) {
        stopPollJob?.cancel()
        stopPollJob = viewModelScope.launch {
            var cycle = 0
            while (isActive) {
                delay(STOP_REFRESH_MS)
                cycle++
                val now = System.currentTimeMillis()

                val predictions = runCatching { api.stopPredictions(stop.id) }.getOrNull()
                if (predictions != null) {
                    stopServices = predictions.services.sortedBy { s -> s.travelMinutes ?: Int.MAX_VALUE }
                    stopRefreshAt = System.currentTimeMillis()
                    seedLiveEtasFromApi(predictions.services)
                    // Quem a API deixou de prever (ônibus passou) sai do tempo real.
                    val apiLines = predictions.services
                        .filter { s -> s.realTimeArrivals(now).isNotEmpty() }
                        .map { it.lineId }
                        .toSet()
                    liveEtas = liveEtas.filterKeys { it in apiLines || it in localLiveLines }
                }

                if (cycle % 4 != 0) continue

                // Fallback local: linhas sem previsão da API e as que já vinham dele.
                val pending = stopServices
                    .filter { it.lineId.isNotBlank() && it.lineId !in liveEtas }
                    .sortedBy { it.travelMinutes ?: Int.MAX_VALUE }
                    .distinctBy { it.lineId }
                val limiter = Semaphore(ETA_CONCURRENCY)
                coroutineScope {
                    (pending + stopServices.filter { it.lineId in localLiveLines })
                        .distinctBy { it.lineId }
                        .forEach { service ->
                            launch {
                                val result = limiter.withPermit {
                                    runCatching { nearestArrival(api, service.lineId, stop) }
                                }
                                val arrival = result.getOrNull()
                                if (arrival != null) {
                                    liveEtas = liveEtas + (service.lineId to listOf(arrival))
                                    localLiveLines += service.lineId
                                } else if (result.isSuccess) {
                                    liveEtas = liveEtas - service.lineId
                                    localLiveLines -= service.lineId
                                }

                                // Grade vencida (última partida do dia já passou): rebusca.
                                val current = System.currentTimeMillis()
                                if (nextScheduledMinutes(service.lineId, current) == null) {
                                    val arrivals = fetchScheduledEtas(service)
                                    if (arrivals.isNotEmpty()) {
                                        scheduledEtas = scheduledEtas + (service.lineId to arrivals)
                                    }
                                }
                            }
                        }
                }
            }
        }
    }

    /**
     * Minutos até a próxima chegada pela grade — o mesmo número que o painel
     * da linha mostra como "prevista". `null` quando não há partida futura.
     */
    fun nextScheduledMinutes(lineId: String, nowMs: Long = System.currentTimeMillis()): Int? =
        nextScheduled(lineId, nowMs)?.let { etaMinutes(it.etaMs, nowMs) }

    /** Próxima chegada pela grade (com o dia), para a lista rotular "amanhã". */
    fun nextScheduled(lineId: String, nowMs: Long = System.currentTimeMillis()): ScheduledArrival? =
        scheduledEtas[lineId]?.firstOrNull { it.etaMs > nowMs }

    fun closeStopSheet() {
        servicesJob?.cancel()
        liveEtasJob?.cancel()
        scheduledEtasJob?.cancel()
        stopPollJob?.cancel()
        sheetStop = null
        stopServices = emptyList()
        localLiveLines.clear()
        servicesError = null
        liveEtas = emptyMap()
        scheduledEtas = emptyMap()
    }

    /**
     * Reconsulta o que está na tela quando o app volta do segundo plano. O Android
     * congela o processo em cache e a lista ficava com a foto de antes de abrir o
     * WhatsApp; aqui o refresh é imediato, sem esperar o próximo ciclo de 15 s.
     */
    fun refreshOnResume() {
        val now = System.currentTimeMillis()
        if (now - lastResumeRefreshMs < RESUME_REFRESH_MIN_MS) return
        lastResumeRefreshMs = now

        selected?.let { refreshLine() }
        sheetStop?.let { stop -> refreshStopNow(stop) }

        val onMap = selected == null && sheetStop == null &&
            !searchOpen && !settingsOpen && !favoritesOpen
        if (onMap) {
            lastQueryBox?.let { (sw, ne) ->
                lastViewportKey = null // força refazer a busca da viewport atual
                loadViewport(sw, ne)
            }
        }
    }

    /** Um ciclo imediato do polling da parada (usado ao voltar ao app). */
    private fun refreshStopNow(stop: LineStop) {
        viewModelScope.launch { refreshStopData(stop) }
    }

    /** Pull-to-refresh: puxar a lista recarrega a parada e mostra o indicador. */
    fun refreshStop() {
        val stop = sheetStop ?: return
        if (refreshingStop) return
        viewModelScope.launch {
            refreshingStop = true
            try {
                refreshStopData(stop)
            } finally {
                refreshingStop = false
            }
        }
    }

    /** Um ciclo de atualização da parada: previsões da API + fallback local. */
    private suspend fun refreshStopData(stop: LineStop) {
        val predictions = runCatching { api.stopPredictions(stop.id) }.getOrNull() ?: return
        stopServices = predictions.services.sortedBy { s -> s.travelMinutes ?: Int.MAX_VALUE }
        stopRefreshAt = System.currentTimeMillis()
        seedLiveEtasFromApi(predictions.services)
        val apiLines = predictions.services
            .filter { it.realTimeArrivals().isNotEmpty() }
            .map { it.lineId }
            .toSet()
        liveEtas = liveEtas.filterKeys { it in apiLines || it in localLiveLines }

        // Linha sem previsão da API: recalcula localmente agora.
        startLiveEtas(
            stop,
            predictions.services.filter { it.lineId !in liveEtas },
            Semaphore(ETA_CONCURRENCY),
        )

        // Grade que já acabou (ou envelheceu no segundo plano): rebusca.
        val limiter = Semaphore(ETA_CONCURRENCY)
        coroutineScope {
            predictions.services
                .filter { nextScheduledMinutes(it.lineId) == null }
                .forEach { service ->
                    launch {
                        val arrivals = limiter.withPermit { fetchScheduledEtas(service) }
                        if (arrivals.isNotEmpty()) {
                            scheduledEtas = scheduledEtas + (service.lineId to arrivals)
                        }
                    }
                }
        }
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
        refreshScheduledEtas(service)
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

    fun refreshLine(showIndicator: Boolean = false) {
        val ref = selected ?: return
        viewModelScope.launch {
            if (showIndicator) refreshingLine = true
            try {
                runCatching { api.vehicles(ref.id) }
                    .onSuccess {
                        vehicles = it
                        lastRefreshAt = System.currentTimeMillis()
                    }
                    .onFailure { lineError = it.message ?: "Falha ao atualizar posições" }
            } finally {
                if (showIndicator) refreshingLine = false
            }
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
        scheduledEtasJob?.cancel()
        stopPollJob?.cancel()
        super.onCleared()
    }
}
