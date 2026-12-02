package dev.poabus.ui

import dev.poabus.data.Arrival
import dev.poabus.data.etaMinutes

/**
 * Formatação de texto de endereço e distância, compartilhada entre as telas.
 * Endereço vem longo da API: "Av. X 123, Bairro, Cidade - RS, CEP, Brasil".
 */
internal fun shortAddress(raw: String?): String {
    if (raw.isNullOrBlank()) return "Parada sem nome"
    val head = raw.substringBefore(", Brasil")
    val parts = head.split(", ")
        .map { it.trim() }
        .filter {
            it.isNotBlank() &&
                !it.startsWith("Porto Alegre") &&
                !it.startsWith("Rio Grande do Sul")
        }
    val street = parts.firstOrNull() ?: return raw
    val neighborhood = parts.getOrNull(1)
        ?.takeIf { it.length <= 40 && !it.any { c -> c.isDigit() } }
    return if (neighborhood != null) "$street — $neighborhood" else street
}

internal fun formatDistance(meters: Double): String =
    if (meters < 950) "${meters.toInt()} m" else "%.1f km".format(meters / 1000).replace('.', ',')

/** Horário "HH:mm" para previstos de outro dia ("amanhã 06:28"). */
internal fun clockLabel(epochMs: Long): String =
    java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(epochMs))

/** De quanto em quanto tempo a lista/painel da parada recalculam os minutos na tela. */
internal const val STOP_TICK_MS = 15_000L

/** Tolerância para o ônibus atrasado continuar contando como "tempo real". */
private const val LIVE_GRACE_MS = 2 * 60_000L

/**
 * Minutos do ETA por GPS já decaídos para [nowMs] (0 = sem ETA absoluto).
 * Devolve `null` quando o ônibus já deveria ter passado há mais de [LIVE_GRACE_MS],
 * para a linha cair de volta na grade em vez de ficar em "agora" para sempre.
 */
internal fun liveMinutesOf(arrival: Arrival?, nowMs: Long): Int? {
    if (arrival == null) return null
    if (arrival.etaMs <= 0L) return arrival.minutes
    if (nowMs > arrival.etaMs + LIVE_GRACE_MS) return null
    return etaMinutes(arrival.etaMs, nowMs)
}

/**
 * Texto do ETA. Como o arredondamento é para cima, "1 min" significa, por
 * construção, menos de 60 s — nesse caso avisamos que o ônibus está chegando
 * em vez de repetir "1 min" até sumir.
 */
internal fun etaLabel(minutes: Int?): String = when {
    minutes == null -> "—"
    minutes <= 0 -> "agora"
    minutes == 1 -> "chegando"
    else -> "$minutes min"
}
