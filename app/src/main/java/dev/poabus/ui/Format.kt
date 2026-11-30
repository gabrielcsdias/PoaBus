package dev.poabus.ui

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
