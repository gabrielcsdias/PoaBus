# PoaBus — ícone adaptativo Android (camadas)

Desenho-fonte: `logo-mark.svg` (o mesmo desenho, reorganizado nas duas camadas abaixo).
Canvas de cada camada: **108 × 108 dp**, full-bleed. O launcher aplica a máscara
(círculo, squircle, rounded square) — o desenho não pode depender de nenhum formato.

## Background layer

- Cor sólida **`#0B1220`** (Ink), full-bleed, sem gradiente, sem detalhe, sem texto.
- Mesma cor nos dois modos (DESIGN §1.2): o ícone não muda entre tema claro e escuro.

## Foreground layer

- **O que vai:** os três elementos da marca, nesta ordem diagonal (canto inferior
  esquerdo → superior direito):
  1. bloco do veículo — retângulo 13 × 10,5 com raio 3,8, rotacionado −45°,
     preenchido `#F87171`, com **furo circular Ø4,6 vazado** (transparente);
  2. traçado da linha — barra de 9 de espessura, pontas arredondadas, preenchida
     com gradiente de 2 paradas `#2563EB` → `#60A5FA`;
  3. ponto de parada — anel com raio 6 e espessura 5, cor `#2DD4BF`, furo Ø7 vazado.
- **Safe zone (66 dp):** todo o desenho cabe no círculo de **Ø62 dp centrado em
  (54, 54)** — folga de 2 dp até a borda da safe zone. Nada importante (ponta de
  traço, furo, aresta de bloco) pode sair desse círculo. As medidas acima já estão
  nesse círculo; ao mexer no desenho, recalcular a distância máxima ao centro (≤31).
- Furos (janela do veículo e centro do anel) são **vazados**, não pintados com a cor
  de fundo — assim funcionam sobre qualquer background da camada de trás.
- Sem texto, sem sombra, sem contorno, sem filtro, sem `<image>`.

## Versão monocromática (Android 13+ — themed icon)

- **O que sobra:** só as **silhuetas** — uma barra de pontas arredondadas (linha),
  um anel (ponto) e um retângulo arredondado com um furo (veículo) — tudo em uma
  única cor (a cor monocromática do tema), sem gradiente e sem fundo próprio.
- Os dois vazados continuam vazados; as três formas permanecem distinguíveis em cor
  única por causa das silhuetas distintas (sólido com furo × anel × barra).
- Fundo: o launcher usa a background layer com a cor do tema. Se o launcher não
  aplicar theming, cair para `#0B1220` com os elementos em uma cor clara.
- Não simplificar mais: nenhum dos três elementos é dispensável na versão mono.

## Fallback (sem theming / Android < 13)

- Usar `logo-mark.svg` como ícone completo (background + foreground no mesmo arquivo).
