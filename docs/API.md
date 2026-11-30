# Cittamobi — API de transporte (Porto Alegre)

Descoberto em 2026-11-28 a partir do APK `br.com.cittabus` v7.2.166 (`versionCode` 922),
via blutter (Dart 3.11.5) + sondagem HTTP. Uso pessoal.

## Credenciais

Vêm em texto puro do próprio APK, em `assets/flutter_assets/environment/.prod`:

```
CORE_USERNAME=<chave pública extraída do APK oficial>
```

O valor **não é versionado neste repositório**. Para rodar o app, extraia a sua do APK
(ou do arquivo citado acima) e coloque em `local.properties`:

```properties
cittamobi.username=<chave>
```

O app envia isso como um **header simples** chamado `username` em toda request.
Implementado em `CittamobiCoreInterceptor` (`onRequest` faz
`options.headers.addAll({"username": AppEnv.coreUsername, "Content-Type": "application/json"})`).
No PoaBus a chave chega ao código via `BuildConfig.CITTAMOBI_USERNAME` (`app/build.gradle.kts`).

Sem esse header: `403`. Com ele: `200`.

## Detalhe que quebra cliente naive

A API é Spring e **exige `Content-Type: application/json` mesmo em GET**.
Sem esse header, GETs voltam `415 Unsupported Media Type`.

## Base URL

```
https://core.cittamobi.com.br
```

(outros hosts do app: `api.cittamobi.com.br` = Tomcat/admin + recarga,
`recarga.`, `campanha.`, `static.` — não usados aqui)

## Região

A API é multi-cidade. O parâmetro `a` (agência/região) é obrigatório em vários endpoints.

Porto Alegre = **`a=136`** (confirmado em `sponsored_region_config` do Firebase Remote Config
do projeto `cittati-cittabus`; valor de nome `"Porto Alegre"`).

O endpoint `/agency/region/list` devolve caixas geográficas por `transitAgencyid`, mas os IDs
desse endpoint **não** são os mesmos de `a` — não dá para mapear cidade por lá.

## Endpoints verificados

### 1. Busca de linha (funciona)

```
GET /search/q?q={termo}&a=136&lat={lat}&lng={lng}
Headers: username, Content-Type: application/json
```

Retorna array de 20 itens. Cada um:

```json
{
  "routeCode": "T1",
  "routeMnemonic": "Triângulo / UERGS",
  "serviceMnemonic": "Transversal 1 - Norte/Sul",
  "id": "5adb5892-8cbc-11f1-8b2a-0200170a1991",
  "activeVehicles": 0,
  "hasRealTime": false,
  "vehicles": [],
  "alerts": [],
  "modal": 0
}
```

`id` é UUID e serve como `serviceId` nas chamadas abaixo.
`serviceId`/`routeId` vêm `null` — o UUID em `id` é o que importa.
`activeVehicles`/`hasRealTime` no resultado da busca não são confiáveis (vieram 0 mesmo com veículos ativos).

Fixture: `docs/fixtures/search_T1.json`

### 2. Posições em tempo real (o que interessa)

```
GET /vehicles/service/{id}
```

Retorna array de veículos:

```json
{
  "prefix": "22",
  "lat": -30.011749267578125,
  "lng": -51.16981887817383,
  "bearing": 271,
  "averageSpeed": 1.820883070858781,
  "lastUpdate": 1795879149000,
  "graphEdgePercentage": 0.38791042235932244,
  "transitServiceStopSequence": 5,
  "id": "22",
  "wheelchair": false,
  "climatized": false
}
```

- `lastUpdate` é epoch ms; no teste estava ~0–60 s atrás → tempo real de verdade.
- `transitServiceStopSequence` é o índice da parada mais próxima **no array de `stops`** do
  endpoint 3 (mesma ordem). É o atalho para saber onde o bus está na linha.
- `id`/`prefix` = número do carro.
- `plate`, `prediction`, `ts`, `distanceToNextStop` vêm zerados/null nesta versão.

Fixture: `docs/fixtures/vehicles_T1.json`

### 3. Traçado + paradas da linha

```
GET /stops/service/v2/{id}
```

Retorna:

```json
{
  "polyline": "rhdvDj`dwHt@tFZt@@d@...",     // encoded polyline (Google)
  "stops": [ { "id": "uuid", "mnemonic": "Av. Assis Brasil 4165, ...",
               "location": {"lat": ..., "lng": ...}, "bearing": 270, "kind": 1 } ]
}
```

- `polyline` é polyline encoded padrão Google (`precision 5`).
- `stops[].mnemonic` já vem com endereço legível do Nominatim/Google.
- `stops[].id` é o `stopId` usado no endpoint de previsão.

Fixture: `docs/fixtures/stops_T1.json`

### 4. Previsão por linha+parada

```
GET /prediction/service/{serviceId}/{stopId}
```

Verificado: 200, 5,7 KB. Retorna o mesmo modelo do item de busca, com
`predictionType: "DEPARTURE"` e `vehicles[]` = partidas programadas (tabela horária),
sem dados de tempo real (`plate: null`, `predictionSeconds: 0`).

Serve como **grade horária**, não como previsão de chegada. Para "faltam X min" o
caminho confiável é calcular nós mesmos a partir de `vehicles` + `stops`.

`totalTravelTimeUntilStopSeconds` é o **percurso** da origem até a parada, não um ETA:
usá-lo direto faz a parada anunciar "6 min" mesmo quando o próximo ônibus parte em
30 min. O previsto é `departuresByDate` + esse percurso (ver `data/Schedule.kt`), e é
essa a conta que a lista da parada e o painel da linha mostram.

### 5. Outros endpoints mapeados (não testados a fundo)

| Endpoint | Uso |
|---|---|
| `/stops/service/v2/{serviceId}` | paradas + traçado (testado) |
| `/stop/{stopId}` | detalhe da parada |
| `/route/{routeId}/services` | serviços de uma rota |
| `/service/{id}` | detalhe do serviço (retorna objeto nulo se id inválido) |
| `/search/unified` | busca unificada |
| `/prediction/service/departure/byDate?serviceId={id}&date={date}` | partidas por data |
| `/alert/region/fetch/{lat}/{lng}` | alertas da região |
| `/favorite/stop/{userId}`, `/favorite/service/{userId}` | favoritos (precisa de conta) |

## Não resolvido

- **`/stops/viewport?swlat&swlng&nelat&nelng&zoom`** responde `200 []` para qualquer
  cidade/agência testada (PoA 136, Recife 202, Vitória 201). Sem erro, sem dados.
  Não usar. Para listar paradas, usar `/stops/service/v2/{id}` por linha, ou montar
  um índice local a partir do GTFS público.
- `/search/q` com `agencyId` header (em vez de `?a=`) dá `400 code 10001`.

## Dados públicos (independentes do app)

- `https://www.poatransporte.com.br/php/facades/process.php?a=nc&p=%&t=o` → 798 linhas
- `...?a=tp&p=` → 5.436 paradas com as linhas que passam em cada uma
- `...?a=il&p={id}` → traçado da linha
- GTFS estático: `https://dadosabertos.poa.br/dataset/gtfs` (`stop_times`, `shapes`, `trips`, `calendar`, 7,7 MB zip)
- **Não existe** GTFS-RT público para Porto Alegre.

## Artefatos locais

- APK base + splits: `/home/gabriel/apk/splits/`
- `libapp.so` + strings: `/home/gabriel/apk/lib/`
- Decompilação blutter: `/home/gabriel/apk/blutter_out/` (`asm/`, `pp.txt`, `objs.txt`)
- Remote Config completo: `/tmp/opencode/rc.json`
