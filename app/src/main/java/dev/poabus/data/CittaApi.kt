package dev.poabus.data

import dev.poabus.Config
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.io.IOException
import java.io.InterruptedIOException
import java.text.ParseException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

/** Até 2 novas tentativas para 429/5xx. */
private const val MAX_HTTP_RETRIES = 2

/** Erro de conexão tem no máximo 1 retry para não transformar falha de rede em espera. */
private const val MAX_IO_RETRIES = 1

/** Teto de qualquer espera, inclusive quando o servidor manda um Retry-After longo. */
private const val MAX_RETRY_WAIT_MS = 2_000L

private val RETRY_DELAYS_MS = longArrayOf(300L, 900L)

private val HTTP_DATE_PATTERNS = listOf(
    "EEE, dd MMM yyyy HH:mm:ss zzz",   // RFC 1123
    "EEEE, dd-MMM-yy HH:mm:ss zzz",    // RFC 850
    "EEE MMM d HH:mm:ss yyyy",         // asctime
)

/**
 * Repete 429 e 5xx com espera curta e crescente, respeitando `Retry-After`.
 *
 * A abertura de uma parada dispara vários requests ao mesmo tempo; um bloqueio
 * momentâneo do servidor não deve derrubar o painel. Requisições 4xx que não
 * sejam 429 não são repetidas, e erro de conexão tenta só mais uma vez.
 */
private class RetryInterceptor : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        var httpRetries = 0
        var ioRetries = 0

        while (true) {
            val response = try {
                chain.proceed(request)
            } catch (e: IOException) {
                if (ioRetries >= MAX_IO_RETRIES) throw e
                val waitMs = RETRY_DELAYS_MS[(httpRetries + ioRetries).coerceAtMost(RETRY_DELAYS_MS.lastIndex)]
                ioRetries++
                sleepBeforeRetry(waitMs)
                continue
            }

            val retryable = response.code == 429 || response.code in 500..599
            if (!retryable || httpRetries >= MAX_HTTP_RETRIES) return response

            val waitMs = retryAfterMillis(response)
                ?: RETRY_DELAYS_MS[httpRetries.coerceAtMost(RETRY_DELAYS_MS.lastIndex)]
            response.close()
            httpRetries++
            sleepBeforeRetry(waitMs)
        }
    }

    /** `Retry-After` em segundos ou em data HTTP, sempre limitado ao teto. */
    private fun retryAfterMillis(response: Response): Long? {
        val raw = response.header("Retry-After")?.trim().orEmpty()
        if (raw.isEmpty()) return null
        raw.toLongOrNull()?.let { return (it * 1000L).coerceIn(0L, MAX_RETRY_WAIT_MS) }
        val at = parseHttpDate(raw) ?: return null
        return (at - System.currentTimeMillis()).coerceIn(0L, MAX_RETRY_WAIT_MS)
    }

    private fun parseHttpDate(raw: String): Long? {
        for (pattern in HTTP_DATE_PATTERNS) {
            try {
                return SimpleDateFormat(pattern, Locale.US)
                    .apply { isLenient = false }
                    .parse(raw)
                    ?.time
            } catch (_: ParseException) {
                // tenta o próximo formato
            }
        }
        return null
    }

    private fun sleepBeforeRetry(ms: Long) {
        try {
            Thread.sleep(ms.coerceIn(0L, MAX_RETRY_WAIT_MS))
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            throw InterruptedIOException("retry interrompido")
        }
    }
}

class CittaApi(
    private val client: OkHttpClient = defaultClient(),
) {
    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        explicitNulls = false
    }

    suspend fun search(query: String, lat: Double, lng: Double): List<SearchItem> {
        val url = Config.BASE_URL.toHttpUrl().newBuilder()
            .addPathSegments("search/q")
            .addQueryParameter("q", query)
            .addQueryParameter("a", Config.REGION_ID.toString())
            .addQueryParameter("lat", lat.toString())
            .addQueryParameter("lng", lng.toString())
            .build()
        return json.decodeFromString(get(url.toString()))
    }

    suspend fun vehicles(serviceId: String): List<Vehicle> =
        json.decodeFromString(get("${Config.BASE_URL}/vehicles/service/$serviceId"))

    suspend fun routeDetail(serviceId: String): RouteDetail =
        json.decodeFromString(get("${Config.BASE_URL}/stops/service/v2/$serviceId"))

    /**
     * Paradas dentro da viewport. A API rejeita caixas grandes devolvendo lista vazia,
     * então o chamador precisa limitar a área (ver MAX_VIEWPORT_AREA).
     */
    suspend fun stopsInViewport(sw: Point, ne: Point): List<LineStop> {
        val url = Config.BASE_URL.toHttpUrl().newBuilder()
            .addPathSegments("stops/viewport")
            .addQueryParameter("swlat", sw.lat.toString())
            .addQueryParameter("swlng", sw.lng.toString())
            .addQueryParameter("nelat", ne.lat.toString())
            .addQueryParameter("nelng", ne.lng.toString())
            .build()
        return json.decodeFromString(get(url.toString()))
    }

    /** Linhas que passam numa parada, com o ETA de cada uma já calculado pela API. */
    suspend fun stopPredictions(stopId: String): StopPredictions =
        json.decodeFromString(get("${Config.BASE_URL}/prediction/stop/$stopId"))

    /**
     * Partidas programadas da origem numa data (grade horária, sem GPS).
     *
     * A chegada numa parada pode ser aproximada por
     * `departureTimestamp + totalTravelTimeUntilStopSeconds * 1000`.
     */
    /** Data no formato yyyy-MM-dd sem depender de java.time (minSdk 24). */
    private fun todayIso(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    suspend fun departuresByDate(serviceId: String, date: String = todayIso()): List<Departure> {
        val url = Config.BASE_URL.toHttpUrl().newBuilder()
            .addPathSegments("prediction/service/departure/byDate")
            .addQueryParameter("serviceId", serviceId)
            .addQueryParameter("date", date.toString())
            .build()
        return json.decodeFromString(get(url.toString()))
    }

    /** Posições de todas as linhas de uma vez, quando o endpoint aceitar lista. */
    suspend fun vehiclesFor(serviceIds: List<String>): Map<String, List<Vehicle>> =
        withContext(Dispatchers.IO) {
            serviceIds.associateWith { id ->
                runCatching { vehicles(id) }.getOrDefault(emptyList())
            }
        }

    private suspend fun get(url: String): String = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(url)
            .header("username", Config.APP_USERNAME)
            .header("Content-Type", "application/json")
            .header("Accept", "application/json")
            .get()
            .build()
        client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                error("HTTP ${response.code} em $url: ${body.take(200)}")
            }
            body
        }
    }

    companion object {
        /**
         * O /stops/viewport devolve lista vazia quando a área pedida passa disso
         * (medido: 0.00018 funciona, 0.00030 não). A checagem é por área, não por lado —
         * 0.030 x 0.006 passa, 0.020 x 0.020 não.
         */
        const val MAX_VIEWPORT_AREA = 0.00018

        private fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            // O retry passa a ser explícito no RetryInterceptor, para o limite de
            // tentativas ser previsível (429/5xx duas vezes, rede uma vez).
            .retryOnConnectionFailure(false)
            .addInterceptor(RetryInterceptor())
            .build()
    }
}
