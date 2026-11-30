package dev.poabus

/**
 * Endereço e configuração da API do Cittamobi.
 *
 * O `username` é um valor público do próprio APK (assets/flutter_assets/environment/.prod):
 * não é senha de conta, é chave de aplicação. Ele NÃO fica no repositório — vem do
 * `local.properties` (`cittamobi.username`) via `BuildConfig`. Ver docs/API.md.
 */
object Config {
    const val BASE_URL = "https://core.cittamobi.com.br"

    /** Chave lida de `local.properties` no build (vazia se não configurada). */
    val APP_USERNAME: String = BuildConfig.CITTAMOBI_USERNAME

    /** Região (agência) de Porto Alegre. Necessária em quase todo endpoint. */
    const val REGION_ID = 136

    const val CENTER_LAT = -30.0277
    const val CENTER_LNG = -51.2287

    /** Intervalo de atualização das posições dos veículos. */
    const val REFRESH_MS = 15_000L
}
