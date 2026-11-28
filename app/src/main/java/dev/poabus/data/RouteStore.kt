package dev.poabus.data

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/** Entrada gravada em disco: quando foi salva + as paradas da linha. */
@Serializable
private data class StoredRoute(
    val savedAt: Long,
    val stops: List<LineStop>,
)

/**
 * Cache de traçado persistido em disco, um arquivo JSON por linha.
 *
 * Guardar em memória (ver [RouteCache]) só ajuda dentro da sessão; fechar o app
 * obrigava a baixar o traçado de todas as linhas de novo. Aqui cada linha vira
 * `filesDir/route_cache/route_<id>.json`, com validade de [TTL_MS] e no máximo
 * [MAX_LINES] arquivos (os mais antigos são apagados).
 *
 * Qualquer falha de leitura/JSON inválido é tratada como "não tem cache":
 * o app simplesmente busca na rede, nunca derruba.
 */
object RouteStore {
    private const val DIR = "route_cache"
    private const val PREFIX = "route_"
    private const val SUFFIX = ".json"
    private const val MAX_LINES = 80
    private const val TTL_MS = 3L * 24 * 60 * 60 * 1000 // 3 dias

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        explicitNulls = false
    }

    private val lock = Any()

    @Volatile
    private var dir: File? = null

    /** Chama uma vez com o `Context` do app (ex.: no `LaunchedEffect` da raiz). */
    fun init(context: Context) {
        val base = File(context.applicationContext.filesDir, DIR)
        runCatching { base.mkdirs() }
        dir = base
        synchronized(lock) { trim() }
    }

    /** Traçado salvo para a linha, ou `null` se ausente/vencido/corrompido. */
    fun load(lineId: String): List<LineStop>? {
        if (lineId.isBlank()) return null
        val file = fileFor(lineId) ?: return null

        val text = runCatching {
            if (file.exists()) file.readText() else null
        }.getOrNull() ?: return null

        val stored = runCatching {
            json.decodeFromString(StoredRoute.serializer(), text)
        }.getOrNull() ?: return null

        if (System.currentTimeMillis() - stored.savedAt > TTL_MS) {
            runCatching { file.delete() }
            return null
        }
        return stored.stops.takeIf { it.isNotEmpty() }
    }

    /** Grava (ou regrava) o traçado da linha e descarta os arquivos mais antigos. */
    fun save(lineId: String, stops: List<LineStop>) {
        if (lineId.isBlank() || stops.isEmpty()) return
        val file = fileFor(lineId) ?: return

        val payload = StoredRoute(System.currentTimeMillis(), stops)
        val text = runCatching {
            json.encodeToString(StoredRoute.serializer(), payload)
        }.getOrNull() ?: return

        synchronized(lock) {
            runCatching { file.writeText(text) }
            trim()
        }
    }

    /** Deixa só os [MAX_LINES] arquivos mais recentes. Chamar com [lock] preso. */
    private fun trim() {
        val base = dir ?: return
        val files = runCatching {
            base.listFiles { f -> f.isFile && f.name.startsWith(PREFIX) && f.name.endsWith(SUFFIX) }
        }.getOrNull() ?: return
        if (files.size <= MAX_LINES) return
        files.sortedBy { it.lastModified() }
            .take(files.size - MAX_LINES)
            .forEach { runCatching { it.delete() } }
    }

    private fun fileFor(lineId: String): File? {
        val base = dir ?: return null
        // lineId é UUID; ainda assim filtramos para nunca gerar nome estranho.
        val safe = lineId.filter { it.isLetterOrDigit() || it == '-' || it == '_' }
        if (safe.isEmpty()) return null
        return File(base, PREFIX + safe + SUFFIX)
    }
}
