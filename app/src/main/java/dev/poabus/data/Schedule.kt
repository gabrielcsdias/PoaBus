package dev.poabus.data

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.ceil

/**
 * Chegada estimada pela grade horária — usada quando a linha não tem GPS
 * cobrindo a parada. `etaMs` já inclui o percurso da origem até a parada.
 */
data class ScheduledArrival(
    val etaMs: Long,
    /** 0 = hoje, 1 = amanhã. Amanhã a UI mostra o horário em vez de minutos. */
    val dayOffset: Int,
)

/** Abaixo disso de partidas futuras no dia, a grade de amanhã também é buscada. */
const val MIN_FUTURE_DEPARTURES = 2

/** Minutos até [etaMs], arredondando para cima como o resto do app. */
fun etaMinutes(etaMs: Long, nowMs: Long): Int =
    ceil((etaMs - nowMs) / 60_000.0).toInt().coerceAtLeast(0)

/**
 * Chegadas futuras de uma parada pela grade horária.
 *
 * `departuresMs` são as partidas da origem (`/prediction/service/departure/byDate`)
 * e [travelSeconds] é o percurso até a parada (`totalTravelTimeUntilStopSeconds`).
 * A partida sozinha não é ETA: sem GPS, a chegada é partida + percurso — a mesma
 * conta nas duas telas que mostram previsão.
 *
 * Partidas cuja chegada já passou são descartadas e duas chegadas no mesmo minuto
 * aparecem uma vez só (exibir "10 min" duas vezes não informa nada).
 */
fun scheduledArrivals(
    departuresMs: List<Long>,
    travelSeconds: Int?,
    dayOffset: Int,
    nowMs: Long,
    limit: Int = Int.MAX_VALUE,
): List<ScheduledArrival> {
    val travelMs = (travelSeconds ?: 0).toLong() * 1000L
    return departuresMs.asSequence()
        .filter { it > 0 }
        .map { ScheduledArrival(it + travelMs, dayOffset) }
        .filter { it.etaMs > nowMs }
        .sortedBy { it.etaMs }
        .distinctBy { etaMinutes(it.etaMs, nowMs) }
        .take(limit)
        .toList()
}

/** Data yyyy-MM-dd relativa a hoje, sem java.time (minSdk 24 sem desugaring). */
fun isoDateDaysFromToday(days: Int): String {
    val cal = Calendar.getInstance()
    cal.add(Calendar.DAY_OF_YEAR, days)
    return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cal.time)
}
