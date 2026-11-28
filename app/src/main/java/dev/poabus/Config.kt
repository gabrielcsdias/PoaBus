package dev.poabus

/**
 * Endereço e credenciais da API do Cittamobi.
 *
 * O `username` é um valor público do próprio APK (assets/flutter_assets/environment/.prod).
 * Não é senha de conta, é chave de aplicação. Ver docs/API.md.
 */
object Config {
    const val BASE_URL = "https://core.cittamobi.com.br"

    const val APP_USERNAME =
        "REDACTED"

    /** Região (agência) de Porto Alegre. Necessária em quase todo endpoint. */
    const val REGION_ID = 136

    const val CENTER_LAT = -30.0277
    const val CENTER_LNG = -51.2287

    /** Intervalo de atualização das posições dos veículos. */
    const val REFRESH_MS = 15_000L
}
