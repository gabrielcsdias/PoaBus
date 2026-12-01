# PoaBus

App pessoal de rastreio de ônibus de Porto Alegre em tempo real. Substitui o Cittamobi
para uso próprio: sem login, sem anúncios, sem recarga, com o ETA calculado aqui.

Kotlin + Jetpack Compose + MapLibre (tiles OpenStreetMap, sem API key).

## Como rodar

```bash
./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n dev.poabus/.MainActivity
```

Requisitos: JDK 17, Android SDK com `platforms/android-36` e `build-tools/36.0.0`.
`local.properties` (fora do git) precisa de duas chaves:

```properties
sdk.dir=/caminho/para/Android/Sdk
cittamobi.username=<chave pública extraída do APK do Cittamobi>
```

Sem `cittamobi.username` o build compila, mas a API responde `403` — ver `docs/API.md`.

## Como funciona

1. `GET /search/q?q=<termo>&a=136&lat&lng` → lista de linhas, cada uma com um `id` UUID.
2. `GET /stops/service/v2/{id}` → polyline do traçado + paradas ordenadas.
3. `GET /vehicles/service/{id}` → posições GPS ao vivo dos veículos da linha (polling de 15 s).
4. O tempo real usa a previsão da própria API (`vehicles[].prediction` dos veículos
   `MESSAGE`) — a mesma que o app oficial mostra. Quando a API não dá previsão para uma
   linha, o app calcula localmente: distância pelas paradas restantes ÷ velocidade média
   reportada, com piso de velocidade e 20 s de dwell por parada.
5. Sem GPS cobrindo a parada, o previsto é **partida programada + percurso**
   (`/prediction/service/departure/byDate` + `totalTravelTimeUntilStopSeconds`).
   O percurso sozinho não é ETA e não é exibido como tal — a lista da parada e o
   painel da linha usam essa mesma conta, então mostram o mesmo minuto.

Credenciais e contrato completo da API em [`docs/API.md`](docs/API.md). As credenciais são
valores públicos do próprio APK do Cittamobi, não uma conta.

## Estado

Verificado no aparelho:

- mapa vetorial (OpenFreeMap) com variante escura própria em `assets/style_dark.json`
- paradas próximas com distância **a partir da sua localização**, não do centro do mapa
- tocar na parada mostra as linhas que passam ali com ETA e procedência
  (`tempo real` quando há veículo com GPS, `previsto` quando é partida + percurso),
  atualizando sozinho: GPS reconsultado a cada 15 s e o minuto cai entre as consultas
- favoritos de parada e de linha (persistidos em SharedPreferences), com prioridade na lista
  da parada e seção "Favoritas" na home — o favorito vale para a linha inteira (todas as
  paradas e direções), casando pelo código ("343"), não pelo id do serviço
- tema claro/escuro/sistema, back do Android navegando por nível
- 26 testes JVM em `app/src/test/` cobrindo polyline, distância, cálculo de ETA, grade e favoritos

## Fonte de dados e limites

Os dados (grade horária, traçados e posições dos ônibus) vêm do backend do **Cittamobi**
(`core.cittamobi.com.br`), acessado com o `username` público do APK deles. **Não é uma API
oficial nem documentada**: o contrato pode mudar ou a chave pode ser bloqueada sem aviso.

Este projeto **não tem vínculo** com a Cittamobi, a EPTC, a SMMU ou a Prefeitura de Porto
Alegre — é uso pessoal, sem fins comerciais. A atribuição aparece também em Configurações.

Limites que o app se impõe para ser um bom vizinho: 4 requests simultâneos, GPS a cada 15 s
só com a parada aberta, traçado em cache (memória + disco) e retry curto em 429/5xx.

Alternativa aberta: o **GTFS estático** da EPTC (`dadosabertos.poa.br`, CC-BY) cobre grade,
traçados e paradas — mas **não existe GTFS-RT público de Porto Alegre**. O tempo real da
cidade é distribuído a apps credenciados (TRI GPS/Bus2, Cittamobi, Moovit, Lá Vem o Ônibus,
Mobi+ Porto Alegre).

## Fila

1. **Chegadas por linha na parada** — ao tocar numa linha dentro de uma parada, ver os
   próximos veículos (2 min, 6 min...) em vez de abrir a linha inteira.
2. **Estrela nas paradas favoritas no mapa.**
3. **Tela de favoritos nas configurações.**
4. **Cache offline** de paradas e traçados: hoje cada pan no mapa refaz request.
5. **Fallback GTFS** — grade horária oficial quando a API falhar ou a linha não tiver veículo.

## Dívida conhecida

- ETA de paradas adjacentes pode oscilar quando há ônibus empilhados (cada parada escolhe o
  melhor veículo, e veículos diferentes servem trechos diferentes).
- Sem CI: a validação é `assembleDebug` + screenshot + os testes JVM.
- O basemap depende do OpenFreeMap (gratuito, mantido por uma pessoa); há fallback raster
  do CARTO se o estilo vetorial não carregar em 8s.

## Screenshots

`docs/screenshots/`
