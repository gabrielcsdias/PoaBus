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
`local.properties` aponta para `/home/gabriel/Android/Sdk`.

## Como funciona

1. `GET /search/q?q=<termo>&a=136&lat&lng` → lista de linhas, cada uma com um `id` UUID.
2. `GET /stops/service/v2/{id}` → polyline do traçado + paradas ordenadas.
3. `GET /vehicles/service/{id}` → posições GPS ao vivo dos veículos da linha (polling de 15 s).
4. O ETA é calculado localmente: distância pelas paradas restantes ÷ velocidade média
   reportada pelo veículo, com piso de velocidade e 20 s de dwell por parada.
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
