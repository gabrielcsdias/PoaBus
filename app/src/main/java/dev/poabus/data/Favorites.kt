package dev.poabus.data

import android.content.Context
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** Parada salva pelo usuário. `name` guarda o endereço bruto que a API devolve. */
@Serializable
data class FavStop(
    val id: String,
    val name: String,
    val lat: Double,
    val lng: Double,
)

/** Linha salva pelo usuário. `code` é o título curto exibido nos chips. */
@Serializable
data class FavLine(
    val id: String,
    val code: String,
    val subtitle: String,
)

/**
 * Favoritos persistidos como JSON no mesmo arquivo do [Prefs]/[LastView].
 * JSON corrompido é tratado como lista vazia, nunca derruba o app.
 */
object Favorites {
    private const val FILE = "poabus_prefs"
    private const val KEY_STOPS = "favorites_stops"
    private const val KEY_LINES = "favorites_lines"

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        explicitNulls = false
    }

    fun stops(context: Context): List<FavStop> =
        read(context, KEY_STOPS, ListSerializer(FavStop.serializer()))

    fun lines(context: Context): List<FavLine> =
        read(context, KEY_LINES, ListSerializer(FavLine.serializer()))

    fun isStop(context: Context, id: String): Boolean = stops(context).any { it.id == id }

    fun isLine(context: Context, id: String): Boolean = lines(context).any { it.id == id }

    /** Alterna a parada e devolve o novo estado (true = passou a ser favorita). */
    fun toggleStop(context: Context, stop: FavStop): Boolean {
        val current = stops(context)
        val exists = current.any { it.id == stop.id }
        val next = if (exists) current.filterNot { it.id == stop.id } else current + stop
        write(context, KEY_STOPS, next, ListSerializer(FavStop.serializer()))
        return !exists
    }

    fun toggleLine(context: Context, line: FavLine): Boolean {
        val current = lines(context)
        val exists = current.any { it.id == line.id }
        val next = if (exists) current.filterNot { it.id == line.id } else current + line
        write(context, KEY_LINES, next, ListSerializer(FavLine.serializer()))
        return !exists
    }

    private fun <T> read(
        context: Context,
        key: String,
        serializer: KSerializer<List<T>>,
    ): List<T> {
        val raw = prefs(context).getString(key, null) ?: return emptyList()
        return runCatching { json.decodeFromString(serializer, raw) }.getOrDefault(emptyList())
    }

    private fun <T> write(
        context: Context,
        key: String,
        value: List<T>,
        serializer: KSerializer<List<T>>,
    ) {
        val raw = runCatching { json.encodeToString(serializer, value) }.getOrNull() ?: return
        prefs(context).edit().putString(key, raw).apply()
    }

    private fun prefs(context: Context) =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
}
