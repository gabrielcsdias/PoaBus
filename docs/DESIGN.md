# PoaBus — spec de design

Documento de design para o app Android/Compose (PoaBus). Sem código.
Base: 5 screenshots em `/tmp/opencode/*.png` + leitura do código atual
(`ui/AppRoot.kt`, `ui/MapCanvas.kt`, `data/Models.kt`, `data/Eta.kt`).
Onde algo já existe, está marcado com **(hoje)** — o objetivo é acertar valores, não redesenhar.

## 0. Base e limites das imagens

Todos os arquivos estão legíveis. O conteúdo observado:

| Arquivo | Conteúdo observado |
|---|---|
| `v3reopen.png` | Detalhe de parada: "R. São Manoel 1641 — Santana", "232 m · 1 linha(s)", linha **439**, ETA "4 min" laranja; marcador âmbar no mapa |
| `v3home.png` | Home: "Paradas próximas" (13), distâncias 89–139 m |
| `recenter.png` | Home: "Paradas próximas" (10), distâncias 59–136 m |
| `stop1.png` | Home: "Paradas próximas" (14), distâncias 61–161 m |
| `fix3.png` | Detalhe de parada: "R. Vicente da Fontoura 1320 — Santana", "129 m · 2 linha(s)", linhas **4382/4383** (badge azul claro), ETA "11 min" quase-preto |

Limites:

- Os nomes dos arquivos não batem 100% com a descrição recebida (ex.: `recenter.png` mostra a
  home, não o detalhe). As recomendações usam o conteúdo observado, não o nome.
- **Não há screenshot da tela de linha** (traçado + lista de paradas) nem do modo escuro.
  Onde a imagem falta (§3 item 2, §4), a base é o código atual — está dito explicitamente.
- O estado "lista de linhas com badge azul claro" aparece em `fix3.png`; nada do que foi
  descrito está faltando de fato.

## 1. Tokens de cor

### 1.1 Tokens (claro / escuro)

**Hoje:** `MaterialTheme` usa `lightColorScheme(primary = Accent)` / `darkColorScheme(primary = Accent)`
— só o `primary` está definido, o resto são defaults Material 3. Os hex abaixo substituem os defaults
e os hex fixos espalhados pelo código.

| Papel | Claro | Escuro |
|---|---|---|
| `background` | `#F8FAFC` | `#070B14` |
| `surface` (painel inferior, sheets, cards) | `#FFFFFF` | `#0F172A` |
| `surfaceVariant` (placeholder do mapa, seleção, badges) | `#F1F5F9` | `#1E293B` |
| `onSurface` | `#0F172A` | `#F1F5F9` |
| `onSurfaceVariant` (metadados, distâncias, estados) | `#64748B` | `#94A3B8` |
| `outline` (divisor 1dp) | `#E2E8F0` | `#334155` |
| `accent` (FAB, foco, links, badge de código) | `#2563EB` | `#60A5FA` |
| `accentContainer` (fundo do badge do código) — extra | `#DBEAFE` | `#1E3A8A` |
| `onAccentContainer` — extra | `#1D4ED8` | `#BFDBFE` |
| **`success` = tempo real** | `#15803D` | `#4ADE80` |
| **`warning` = previsto** | `#B45309` | `#FBBF24` |
| `error` — extra | `#B91C1C` | `#F87171` |
| `header` (status bar + top bar Ink) | `#0B1220` | `#0B1220` |
| `headerOn` / `headerMuted` — extra | `#FFFFFF` / `#94A3B8` | `#FFFFFF` / `#94A3B8` |

### 1.2 Header Ink nos dois modos: recomendo manter

Manter `#0B1220` nos dois modos. Motivos:

1. É a única cor de marca constante nos 5 screenshots e já cobre status bar (`themes.xml`),
   tela de busca e cabeçalho da linha — trocar exigiria refazer as três.
2. Branco sobre Ink ≈ **19:1** nos dois modos: o header não precisa de variante nem de
   regra extra de contraste.
3. Único cuidado no escuro: Ink (`#0B1220`) e `surface` (`#0F172A`) têm contraste ~1,2:1 entre si —
   separar a top bar do conteúdo com um divisor de 1dp `#334155`.

### 1.3 Contraste obrigatório (ETAs em fundo escuro)

- Claro: `#15803D` ≈ **5,0:1** e `#B45309` ≈ **5,0:1** sobre `#FFFFFF` — AA para texto normal.
- Escuro: usar **obrigatoriamente** `#4ADE80` (≈ 10:1) e `#FBBF24` (≈ 10,7:1) sobre `#0F172A`.
- Os hex fixos atuais (`#15803D`/`#B45309` hardcoded em `ServiceRow`, `StopRow`, chip de
  "sem veículo", "GPS há Xs") ficam em ≈ **3,4:1** sobre a surface escura do Material — reprovado
  para rótulo de 10sp. Substituir pelos tokens acima.
- Chip "sem veículo" hoje é fixo `#FFF7ED`/`#9A3412` (fundo claro): no escuro virar
  `warning` a 14% de fundo + texto `warning`.

### 1.4 Mapa (já implementado — referência, não mudar)

| Elemento | Claro | Escuro |
|---|---|---|
| Estilo | OpenFreeMap `positron` | OpenFreeMap `dark` |
| Rota (polyline 5dp) | `#2563EB` | `#60A5FA` |
| Parada (r6, anel branco 2dp) | `#0F766E` | `#2DD4BF` |
| Parada selecionada (r10, anel branco 3dp) | `#F59E0B` | `#F59E0B` |
| Usuário (r7, halo 18%) | `#1D4ED8` | `#60A5FA` |
| Veículo | `#DC2626` | `#F87171` |

No escuro usuário e rota dividem `#60A5FA` — o halo + anel branco do usuário já os separa; manter.

## 2. Hierarquia e espaçamento

### 2.1 Espaçamento (base 4dp)

`4 / 8 / 12 / 16 / 20 / 24 / 32`

- Gutter horizontal das listas: **20dp** (mantém o atual).
- Badge do código → texto: 12dp. Texto → coluna de ETA: 12dp (hoje 10dp; unificar).
- Título → meta: 4dp. Meta → primeira linha: 8dp.
- Divisor: 1dp `outline`. Linhas de lista sem margem lateral no divisor (de ponta a ponta).

### 2.2 Raio de canto

| Onde | Raio |
|---|---|
| Chips de estado (ex.: "sem veículo rastreado") | 8dp |
| Badge do código da linha (mantém) | 10dp |
| FAB recentralizar | 16dp |
| Topo do painel inferior (mantém) | 20dp |
| Barra de busca flutuante, chip de procedência | total (≥28dp) |

### 2.3 Alturas

| Elemento | Altura |
|---|---|
| Top bar Ink | 56dp + inset da status bar |
| Barra de busca flutuante | 56dp; topo = inset status + 12dp; margem H 16dp |
| FAB recentralizar | 56 × 56dp; margem 16dp |
| Painel inferior — home | 296dp fixo (mantém) |
| Painel inferior — detalhe de parada | conteúdo, **mín 176dp, máx 340dp** (hoje fixo 296dp) |
| Linha: parada próxima (home) | **52dp** (hoje ~40dp, abaixo do alvo de toque de 48dp) |
| Linha: linha na parada (detalhe) | 64dp mínimo, até 76dp com nome em 2 linhas |
| Linha: parada da linha | **48dp** (hoje ~40dp) |
| Linha: resultado de busca | 60dp |
| Badge do código | 48 × 32dp, raio 10dp |
| Mapa da tela de linha | 250dp (mantém) |

### 2.4 Tipografia

Família: a do sistema (Roboto). Números (ETA, distância, código, sequência) com
`fontFeatureSettings = "tnum"` para as colunas direitas alinharem. Se algum dia quiser identidade
própria, IBM Plex Sans é o upgrade de baixo risco — os valores valem para qualquer família.

| Papel | Tamanho | Peso | Cor |
|---|---|---|---|
| Título de parada (detalhe do painel) | **17sp** (hoje 14sp) | SemiBold | `onSurface` |
| Título de seção ("Paradas próximas") | 16sp (hoje 15sp) | SemiBold | `onSurface` |
| Meta ("129 m · 2 linhas") | 13sp (hoje 12sp) | Regular | `onSurfaceVariant` |
| Código da linha no badge | 14sp (hoje 13sp) | Bold, tnum | `onAccentContainer` |
| Nome da linha (subtitle) | 13sp | Regular, máx 2 linhas | `onSurface` |
| ETA — detalhe da parada + linhas da parada | **15sp** (hoje 14sp) | Bold, tnum | `success`/`warning` |
| ETA — lista de paradas da linha | **14sp** (hoje 13sp) | Bold, tnum | `success`/`warning` |
| Rótulo "tempo real" / "previsto" | 10sp | SemiBold | `success`/`warning` |
| Distância (home) | 13sp (hoje 12sp) | Medium, tnum | `onSurfaceVariant` |
| Título da linha na top bar | 18sp | Bold | `headerOn` |
| Subtítulo da linha na top bar | 12sp | Medium | `headerMuted` |
| Texto de estado (vazio/erro) | 13sp | Regular | contextual |
| Sequência "00" na lista de paradas | 11sp | Mono | `onSurfaceVariant` |

Regra: título do detalhe (17sp) sempre maior que título de seção (16sp) — hoje está invertido
(14sp vs 15sp).

## 3. Tempo real vs. previsto

### 3.1 Padrão escolhido: ponto de 6dp + rótulo curto

Uma unidade visual: **ponto colorido de 6dp + palavra curta** ("tempo real" | "previsto"),
ambos na cor do token (`success`/`warning`), junto do número do ETA — **o número herda a mesma
cor**. Isso substitui as faixas de urgência atuais (≤3 verde, ≤10 âmbar, resto cinza), que hoje
fazem "11 min" parecer texto comum (`fix3.png`) e competem com o rótulo de procedência na mesma
célula (`v3reopen.png`).

### 3.2 Onde aplicar

1. **Lista de linhas da parada** (`ServiceRow`): coluna direita empilhada —
   `4 min` 15sp Bold + `● tempo real` 10sp SemiBold. Sem ETA: `—` + "sem previsão"
   em `onSurfaceVariant`. **(hoje)** já tem o rótulo, mas sem ponto e com o número pintado por
   urgência — inverter a cor do número para a procedência. O número em `previsto` é
   partida programada + percurso, a mesma conta do primeiro "Prevista" do painel da linha.
2. **Cabeçalho da linha** (top bar Ink): chip `● tempo real` / `● previsto` (fundo = cor a 18%,
   texto = `#4ADE80`/`#FBBF24`, porque é sobre Ink). **(hoje)** a mesma informação aparece duplicada
   na linha de status sob o mapa ("N veículo(s) · atualizado há Xs" + "tempo real · GPS há Xs");
   o chip fica no header e a linha de status fica só com contagem + frescor: "3 veículos · GPS há 12s".
   Sem screenshot dessa tela — definido a partir do código.
3. **Lista de paradas da linha** (`StopRow`): inline `● 12 min` — ponto 6dp + 4dp + número 14sp Bold.
   Sem palavra: a proveniência é uniforme na tela e está declarada no chip do cabeçalho, e a linha
   assim fica em 48dp. **(hoje)** essa lista não marca procedência nenhuma.

### 3.3 Justificativa

Ponto + palavra curta é a única das três opções que não depende só de cor (legível com daltonismo
e em contraste baixo) nem exige um badge por linha, que ficaria pesado na lista de paradas.
Agrupar ponto, palavra e número na mesma cor faz a célula dizer uma única coisa — de onde vem o
ETA — em vez de competir com a faixa de urgência de hoje.

### 3.4 Regras de dado e cor

- `tempo real`: existe veículo com `ageSeconds ≤ 120`. Acima disso o dado vira `previsto`
  (posição velha não é tempo real).
- `previsto`: sem veículo rastreado (`hasTracking == false`), grade horária da API ou fallback GTFS.
- Urgência fica **só no número** (a cor não significa mais "quando chega").
- Cores sempre pelos tokens da §1.1 — nenhum hex fixo.

## 4. Estados: vazio, carregando, erro

| Estado | Texto (curto) | Onde aparece |
|---|---|---|
| Carregando paradas | spinner 16dp, sem texto | canto direito do título do painel, no lugar do contador **(hoje)**; manter a lista anterior visível, não zerar |
| Carregando linhas da parada | "Buscando linhas…" + spinner 16dp | cabeçalho do painel de detalhe |
| Carregando traçado da linha | spinner 32dp `accent` | centralizado no mapa **(hoje)** |
| Atualizando veículos | "atualizando…" no lugar de "atualizado há Xs" | linha de status sob o mapa |
| Nenhuma parada na área | "Nenhuma parada nesta área" **(hoje)** | painel inferior, sob o título |
| Mapa aberto demais (viewport > limite da API) | "Aproxime o mapa para ver paradas" | mesma posição; hoje só clampa a caixa e a lista fica vazia sem explicação |
| Sem veículo rastreado | "Sem veículo rastreado agora" (hoje: "Nenhum veículo reportando agora") | chip no canto superior esquerdo do mapa da linha; todos os ETAs da tela em `previsto` |
| Dado velho / sem conexão | "Sem conexão · atualizado há 45 s" | linha de status sob o mapa, cor `warning` |
| Falha ao carregar paradas | "Não deu para carregar as paradas" + ação "Tentar de novo" | painel inferior, sob o título (hoje: mensagem crua da exceção) |
| Falha ao carregar linhas da parada | "Não deu para carregar as linhas" + "Tentar de novo" | cabeçalho do painel de detalhe |
| Falha na busca | "Não deu para buscar agora" + "Tentar de novo" | sob o campo de busca |
| Busca sem resultado | "Nenhuma linha para «439»" | lista de resultados **(hoje)** |
| Linha sem traçado | "Linha sem traçado disponível" **(hoje)** | centralizado no mapa da linha |
| Sem previsão de chegada | `—` + "sem previsão" | coluna de ETA |
| Parada sem nome | "Parada sem nome" **(hoje)** | na linha da parada |

Ação "Tentar de novo": texto 13sp `accent`, alinhado à direita da mensagem, na mesma linha.

## 5. Três melhorias de maior impacto

1. **Detalhe de parada: ~200dp de branco e plural quebrado** (`fix3.png`, `v3reopen.png`).
   O painel é fixo em 296dp e, com 1–2 linhas, sobra uma laje branca até a borda inferior.
   Mudar para altura por conteúdo (mín 176dp, máx 340dp). Na mesma linha de meta, trocar
   `"${n} linha(s)"` por "1 linha" / "2 linhas" / "3 linhas".

2. **ETA com dois sinais na mesma célula** (`v3reopen.png`: "4 min" laranja; `fix3.png`:
   "11 min" quase-preto). O número ainda é pintado por urgência enquanto o rótulo ao lado já diz
   procedência, e os hex são fixos (reprovados no escuro, §1.3). Aplicar §3.1: número na cor da
   procedência + rótulo com ponto; levar o mesmo padrão para a lista de paradas da linha
   (`StopRow`), que hoje não marca nada; trocar todos os hex fixos por tokens.

3. **Acabamento do painel "Paradas próximas"** (`v3home.png`, `stop1.png`).
   (a) a última linha passa por baixo da barra de gestos — falta `contentPadding` com o inset de
   navegação (24dp); (b) linhas de ~40dp ficam abaixo do alvo de toque de 48dp → 52dp;
   (c) o contador "13" fica solto a 16dp da borda enquanto as distâncias estão a 20dp — alinhar a
   20dp e virar "13 paradas" (12sp, `onSurfaceVariant`) para o número ter contexto.
