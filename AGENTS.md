# PoaBus — notas para agentes

App Android pessoal de rastreio de ônibus de Porto Alegre (Kotlin + Compose + MapLibre).
Substitui o Cittamobi para uso próprio. **Não é afiliado** à Cittamobi, EPTC, SMMU ou à
Prefeitura — ver `README.md` → "Fonte de dados e limites".

## Build e validação

- JDK 17. `local.properties` (fora do git) precisa de `sdk.dir` **e** `cittamobi.username`
  (chave pública extraída do APK oficial). Sem a chave o build passa, mas a API dá `403`.
- `./gradlew :app:testDebugUnitTest :app:assembleDebug --offline`
- APK sai como `app/build/outputs/apk/debug/PoaBus-0.1.<versionCode>.apk`.
- Aparelho: `adb install -r <apk>` (Samsung arm64, `RXCY401KH7W`). O cabo/USB cai com
  frequência — confira `adb devices` antes de dizer que validou.
- 34 testes JVM em `app/src/test/` (ETA, grade, favoritos, geo, polyline, textos).

## Mapa do código

- `data/CittaApi.kt` — **única porta de rede**. Trocar de fonte = mexer aqui + Models.
- `data/Models.kt` — `StopService` (linhas de uma parada), `VehicleLite`
  (`prediction`/`type`), `Arrival` (com `etaMs`) e `StopService.realTimeArrivals()`.
- `data/Schedule.kt` — "previsto" pela grade: `scheduledArrivals(partidas, percurso, dia)`
  e `etaMinutes`. Fonte única do previsto.
- `data/Eta.kt` — cálculo local (distância entre paradas ÷ velocidade + 20 s por parada),
  usado **só** como fallback quando a API não manda `MESSAGE`.
- `data/RouteCache.kt` / `RouteStore.kt` — traçados em memória e disco.
- `ui/PoaViewModel.kt` — estado da parada, polling de 15 s, refresh no `ON_RESUME`.
- `ui/AppRoot.kt` — mapa, sheet, lista da parada e tela da linha.
- `ui/LineArrivalsScreen.kt` — painel da linha na parada (recebe `live`/`scheduled`).
- `ui/RefreshHint.kt` — mini linha "↻ atualiza em Xs".
- `docs/API.md` — contrato descoberto do backend, sem a chave.

## Regras de produto (não quebrar)

- Lista da parada e painel da linha mostram **o mesmo número**: os dois leem
  `liveEtas`/`scheduledEtas` do ViewModel. Não recalcular ETA na tela.
- Tempo real = `prediction` dos veículos `MESSAGE` da API (igual ao app oficial).
  Cálculo local é fallback; a grade é o último recurso.
- `totalTravelTimeUntilStopSeconds` é **percurso**, não ETA.
- Favorito de linha casa pelo **código** ("343"), não pelo `serviceId` — vale em todas as
  paradas/direções; desfavoritar em qualquer uma remove o mesmo favorito.
- A lista da parada sempre abre no topo; tocar em outra parada no mapa fecha o painel.
- ETA `≤ 60 s` aparece como **"chegando"**; `≤ 0` como "agora"; amanhã como "amanhã HH:mm".
- Pull-to-refresh na lista da parada, no painel da linha e na lista de paradas da linha.

## API (o que já morde)

- `prediction` vem em **segundos** e pode ser negativo (ônibus já passou) — filtrar `> 0`.
- `predictionSeconds` vem sempre `0`: não usar.
- `vehicles[]` do `/prediction/stop` pode vir vazio mesmo com a linha ativa; aí cair para
  `/vehicles/service/{id}`.
- `MESSAGE` = previsão em tempo real; `SCHEDULE` = partida + percurso (confere com a nossa
  conta de grade).
- Sem o header `username` → `403`; sem `Content-Type: application/json` até em GET → `415`.
- Sem limite publicado: 4 requests simultâneos, traçado em cache, retry curto em 429/5xx.

## Operação e privacidade

- A chave **não fica no repositório**: vem de `local.properties` via
  `BuildConfig.CITTAMOBI_USERNAME`. Nunca commitar `local.properties` nem APK.
- Releases do GitHub são **só código-fonte** (prerelease, sem asset). O APK vai por fora.
- `versionCode` = minutos desde 2023-11-14T22:13:20Z; `versionName` = `0.1.<versionCode>`;
  tag `v<versionName>`. Nome do APK definido em `androidComponents` no `app/build.gradle.kts`.
- Nada de se passar pelo app oficial (User-Agent/TLS): uso pessoal e volume baixo.
- Entrega do APK: WhatsApp do Gabriel (chat "AAA MEU OI"). O bridge baixa o arquivo por
  URL (rejeita `file://`), então sobe-se num host temporário (tmpfiles) e o link expira.

## Pendências conhecidas

- Sem keystore de release: o APK é debug e o Play Protect avisa ao instalar.
- Não existe GTFS-RT público de Porto Alegre; tempo real só no backend do Cittamobi.
- Sem CI: validação = testes JVM + `assembleDebug` + aparelho.
