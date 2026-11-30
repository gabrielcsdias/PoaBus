package dev.poabus.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DirectionsBus
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.poabus.data.CittaApi
import dev.poabus.data.LineStop
import dev.poabus.data.Point
import dev.poabus.data.ScheduledArrival
import dev.poabus.data.StopService
import dev.poabus.data.Vehicle
import dev.poabus.data.arrivalsFor
import dev.poabus.data.etaMinutes
import dev.poabus.data.nearestStopIndex
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlin.math.abs

/** Quantos horários previstos (grade) listar no painel. */
private const val MAX_PREDICTED = 4

/** Um previsto a menos disso do carro rastreado mais próximo é redundante. */
private const val PREDICTED_GAP_MS = 60_000L

private data class ArrivalsData(
    val loading: Boolean = true,
    val error: Boolean = false,
    val stops: List<LineStop> = emptyList(),
    val vehicles: List<Vehicle> = emptyList(),
    val stopIndex: Int = -1,
)

/**
 * Painel (dentro do mesmo sheet da parada) com os próximos ônibus de UMA linha
 * nesta parada — 2 min, 6 min... em vez de jogar o usuário na linha inteira.
 *
 * [scheduled] vem do ViewModel (grade + percurso) para o primeiro "previsto"
 * ser exatamente o minuto que a lista da parada mostrou para esta linha.
 */
@Composable
fun LineArrivalsPanel(
    service: StopService,
    stop: LineStop,
    scheduled: List<ScheduledArrival>,
    onBack: () -> Unit,
    onOpenLine: () -> Unit,
) {
    var attempt by remember { mutableIntStateOf(0) }
    val api = remember { CittaApi() }
    var data by remember(service.lineId, stop.id) { mutableStateOf(ArrivalsData()) }
    // Trocar de linha/parada recomeça do topo da lista.
    val listState = remember(service.lineId, stop.id) { LazyListState() }

    // Grade horária da origem: nada é buscado aqui. A partida programada + percurso
    // é calculada no ViewModel e chega em [scheduled]; falha da grade só esconde a
    // seção "Previstas".

    LaunchedEffect(attempt, service.lineId, stop.id) {
        while (true) {
            if (data.loading || data.error) {
                data = data.copy(loading = true, error = false)
            }
            try {
                val (route, vehicles) = coroutineScope {
                    val routeDeferred = async { api.routeDetail(service.lineId) }
                    val vehiclesDeferred = async { api.vehicles(service.lineId) }
                    routeDeferred.await() to vehiclesDeferred.await()
                }
                val byId = route.stops.indexOfFirst { it.id == stop.id }
                val index = if (byId >= 0) {
                    byId
                } else {
                    nearestStopIndex(Point(stop.location.lat, stop.location.lng), route.stops)
                }
                data = ArrivalsData(
                    loading = false,
                    error = false,
                    stops = route.stops,
                    vehicles = vehicles,
                    stopIndex = index,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                data = data.copy(loading = false, error = true)
                break
            }
            delay(15_000)
        }
    }

    val ext = LocalExtColors.current
    val arrivals = remember(data.stopIndex, data.stops, data.vehicles) {
        if (data.stopIndex >= 0) {
            arrivalsFor(data.stopIndex, data.vehicles, data.stops)
        } else {
            emptyList()
        }
    }

    // Some com as chegadas que já passaram e com as redundantes frente ao carro
    // rastreado. Sem GPS, o primeiro previsto é o mesmo minuto da lista da parada.
    val nowMs = System.currentTimeMillis()
    val trackedAt = arrivals.map { nowMs + it.minutes * 60_000L }
    val predicted = scheduled
        .filter { it.etaMs > nowMs }
        .filter { eta -> trackedAt.none { abs(it - eta.etaMs) < PREDICTED_GAP_MS } }
        .distinctBy { etaMinutes(it.etaMs, nowMs) }
        .take(MAX_PREDICTED)

    Column(modifier = Modifier.fillMaxSize()) {
        // Mesmo cabeçalho do painel da parada: voltar, nome, procedência.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 4.dp, end = 16.dp, top = 6.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Voltar")
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = service.title,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
                Text(
                    text = shortAddress(stop.mnemonic),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            val tracked = data.vehicles.isNotEmpty()
            val chipColor = if (tracked) ext.success else ext.warning
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(modifier = Modifier.size(6.dp).background(chipColor, CircleShape))
                Spacer(Modifier.width(4.dp))
                Text(
                    text = if (tracked) "tempo real" else "previsto",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = chipColor,
                )
            }
        }

        if (data.loading && data.stops.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxWidth().height(120.dp),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
            }
            return@Column
        }

        if (data.error) {
            Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
                Text(
                    text = "Não consegui carregar as chegadas.",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.error,
                )
                TextButton(onClick = { attempt++ }) {
                    Text("Tentar de novo", fontSize = 13.sp)
                }
            }
            return@Column
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Default.DirectionsBus,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(13.dp),
            )
            Spacer(Modifier.width(6.dp))
            val n = data.vehicles.size
            Text(
                text = buildString {
                    append(if (n == 1) "1 veículo na linha" else "$n veículos na linha")
                    val freshest = data.vehicles.minOfOrNull { it.ageSeconds }
                    if (freshest != null && freshest != Long.MAX_VALUE) {
                        append(" · GPS há ${freshest}s")
                    }
                },
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
            if (arrivals.isEmpty() && predicted.isEmpty()) {
                item {
                    Text(
                        text = "Nenhuma previsão disponível agora",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                    )
                }
            } else {
                itemsIndexed(arrivals) { i, arrival ->
                    ArrivalRow(
                        prefix = arrival.vehicleLabel,
                        minutes = arrival.minutes,
                        provenance = "tempo real",
                        color = ext.success,
                    )
                    if (i != arrivals.lastIndex) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            }

            if (predicted.isNotEmpty()) {
                item {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Text(
                        text = "Previstas",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 20.dp, top = 10.dp, bottom = 2.dp),
                    )
                }
                predicted.forEachIndexed { i, p ->
                    item {
                        ArrivalRow(
                            prefix = null,
                            minutes = etaMinutes(p.etaMs, nowMs),
                            timeLabel = if (p.dayOffset > 0) "amanhã ${clockLabel(p.etaMs)}" else null,
                            provenance = "previsto",
                            color = ext.warning,
                        )
                        if (i != predicted.lastIndex) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        }
                    }
                }
            }

            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    TextButton(onClick = onOpenLine) {
                        Text(
                            text = "Ver a linha inteira",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ArrivalRow(
    prefix: String?,
    minutes: Int,
    provenance: String,
    color: androidx.compose.ui.graphics.Color,
    timeLabel: String? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (prefix != null) {
                Box(
                    modifier = Modifier
                        .size(40.dp, 28.dp)
                        .background(
                            MaterialTheme.colorScheme.surfaceVariant,
                            RoundedCornerShape(8.dp),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = prefix,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
                Spacer(Modifier.width(12.dp))
            }
            Text(
                text = if (prefix != null) "carro $prefix" else "horário previsto",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = timeLabel ?: if (minutes <= 0) "agora" else "$minutes min",
                fontSize = if (timeLabel != null) 14.sp else 16.sp,
                fontWeight = FontWeight.Bold,
                color = color,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(modifier = Modifier.size(6.dp).background(color, CircleShape))
                Spacer(Modifier.width(4.dp))
                Text(
                    text = provenance,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = color,
                )
            }
        }
    }
}
