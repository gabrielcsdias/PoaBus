package dev.poabus.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.poabus.data.Arrival
import dev.poabus.data.LineStop
import dev.poabus.data.ScheduledArrival
import dev.poabus.data.StopService
import dev.poabus.data.etaMinutes
import kotlinx.coroutines.delay
import kotlin.math.abs

/** Quantos horários previstos (grade) listar no painel. */
private const val MAX_PREDICTED = 4

/** Um previsto a menos disso do carro rastreado mais próximo é redundante. */
private const val PREDICTED_GAP_MS = 60_000L

/**
 * Painel (dentro do mesmo sheet da parada) com os próximos ônibus de UMA linha
 * nesta parada — 2 min, 6 min... em vez de jogar o usuário na linha inteira.
 *
 * [live] e [scheduled] vêm do ViewModel, os mesmos números da lista da parada:
 * tempo real é a previsão da própria API e "previsto" é partida + percurso.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LineArrivalsPanel(
    service: StopService,
    stop: LineStop,
    live: List<Arrival>,
    scheduled: List<ScheduledArrival>,
    lastRefreshMs: Long,
    refreshing: Boolean,
    onRefresh: () -> Unit,
    onBack: () -> Unit,
    onOpenLine: () -> Unit,
) {
    // Trocar de linha/parada recomeça do topo da lista.
    val listState = remember(service.lineId, stop.id) { LazyListState() }

    // O ViewModel atualiza a cada 15 s; o tick faz o minuto cair entre os ciclos.
    var tick by remember(service.lineId, stop.id) { mutableIntStateOf(0) }
    LaunchedEffect(service.lineId, stop.id) {
        while (true) {
            delay(STOP_TICK_MS)
            tick++
        }
    }
    val nowMs = remember(tick) { System.currentTimeMillis() }
    val ext = LocalExtColors.current

    // Some com as chegadas que já passaram e com as redundantes frente ao carro
    // rastreado. Sem GPS, o primeiro previsto é o mesmo minuto da lista da parada.
    val trackedAt = live.map { if (it.etaMs > 0L) it.etaMs else nowMs + it.minutes * 60_000L }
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
            val chipColor = if (live.isNotEmpty()) ext.success else ext.warning
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(modifier = Modifier.size(6.dp).background(chipColor, CircleShape))
                Spacer(Modifier.width(4.dp))
                Text(
                    text = if (live.isNotEmpty()) "tempo real" else "previsto",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = chipColor,
                )
            }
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
            // "a caminho" = os mesmos veículos que aparecem como tempo real abaixo.
            val freshest = live.map { it.ageSeconds }.filter { it != Long.MAX_VALUE }.minOrNull()
            Text(
                text = buildString {
                    val n = live.size
                    append(
                        when (n) {
                            0 -> "sem veículo a caminho"
                            1 -> "1 veículo a caminho"
                            else -> "$n veículos a caminho"
                        }
                    )
                    if (freshest != null) append(" · GPS há ${freshest}s")
                },
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Spacer(Modifier.width(6.dp))
            RefreshHint(lastRefreshMs, STOP_REFRESH_MS)
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        PullToRefreshBox(
            isRefreshing = refreshing,
            onRefresh = onRefresh,
            modifier = Modifier.fillMaxSize(),
        ) {
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
            if (live.isEmpty() && predicted.isEmpty()) {
                item {
                    Text(
                        text = "Nenhuma previsão disponível agora",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                    )
                }
            } else {
                itemsIndexed(live) { i, arrival ->
                    ArrivalRow(
                        prefix = arrival.vehicleLabel,
                        minutes = liveMinutesOf(arrival, nowMs) ?: arrival.minutes,
                        provenance = "tempo real",
                        color = ext.success,
                    )
                    if (i != live.lastIndex) {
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
                text = timeLabel ?: etaLabel(minutes),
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
