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
 * Chave do favorito: o código da linha ("343"), não o `serviceId`.
 *
 * A API cria um serviço por direção/parada, então o `id` de "343 Campus / Ipiranga"
 * muda conforme a parada. Favoritar por `id` fazia a estrela sumir na parada do
 * outro lado da rua. Só quem não tem código cai para o `id`.
 */
private fun favoriteKey(id: String, code: String): String {
    val key = code.trim()
    return if (key.isEmpty() || key == "?") "id:$id" else "code:$key"
}

/** true quando esta linha salva é a mesma linha de [id]/[code] em outra parada. */
fun FavLine.matches(id: String, code: String): Boolean =
    favoriteKey(this.id, this.code) == favoriteKey(id, code)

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
            .distinctBy { favoriteKey(it.id, it.code) }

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
        // Casa pelo código: desfavoritar em outra direção remove o favorito salvo nela.
        val exists = current.any { it.matches(line.id, line.code) }
        val next = if (exists) {
            current.filterNot { it.matches(line.id, line.code) }
        } else {
            current + line
        }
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
