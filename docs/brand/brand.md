# PoaBus — marca

## Conceito
A marca é a legenda do mapa do app reduzida a três formas — traçado da linha (azul), ponto de parada
(anel teal) e veículo (bloco vermelho) — alinhados na diagonal como um percurso em movimento. O quadrado
Ink `#0B1220` é o mesmo header do app nos dois modos: a marca nasce dentro da identidade do produto.

## Paleta
| Papel | Hex (claro / escuro) | Onde entra |
|---|---|---|
| Ink (header) | `#0B1220` nos dois modos | fundo do mark e do ícone |
| Accent | `#2563EB` / `#60A5FA` | linha da rota (gradiente de 2 paradas no mark escuro) |
| Ponto de parada (DESIGN §1.4) | `#0F766E` / `#2DD4BF` | anel |
| Veículo (DESIGN §1.4) | `#DC2626` / `#F87171` | bloco |
| Superfície | `#FFFFFF` / `#0F172A` | fundo da variante light e do app |
| Tempo real / previsto | `#15803D`·`#4ADE80` / `#B45309`·`#FBBF24` | só no app (ETA), nunca na marca |

Contraste calculado por inspeção (não houve render): `#60A5FA` 7,4:1 e `#2DD4BF` 10,1:1 sobre Ink;
`#2563EB` 5,2:1, `#0F766E` 5,5:1 e `#DC2626` 4,8:1 sobre branco; `#2563EB` sobre Ink = 3,6:1 (gráfico ≥ 3:1).

## Regras de uso
- Espaçamento livre mínimo ao redor do mark: metade do lado do mark.
- Tamanho mínimo: mark 24 px (digital) / 8 mm (impresso); wordmark 96 px de largura.
- Fundo claro → `logo-mark-light.svg` ou wordmark; fundo Ink/escuro → `logo-mark.svg`.
- Nunca trocar a ordem linha → ponto → veículo nem reespaçar os três elementos.

## Não fazer
- Não girar, distorcer, inclinar, espelhar ou recortar o mark; não contorná-lo.
- Não aplicar sombra, brilho, textura ou gradiente além do de 2 paradas já definido.
- Não colocar texto, ícone ou símbolo dentro do quadrado.
- Não usar cores de ETA (success/warning) nem cores de outras marcas no lugar das da paleta.
- Não usar a variante light sobre fundo escuro (nem o contrário).

## Decisões (ambiguidades do briefing)
1. "Ônibus" = marcador de veículo do mapa (bloco vermelho com furo), não desenho literal — não sobreviveria a 48 px.
2. Teal e vermelho vêm do mapa (DESIGN §1.4), não de success/warning.
3. Variante light usa tokens do modo claro porque os do modo escuro ficam < 3:1 sobre branco.
4. Quadrado sem raio: quem arredonda é a máscara do adaptive icon.
5. Wordmark mantém font-family com fallback genérico (sem webfont, sem paths) até haver renderizador.
6. `logo-mark-light.svg` = quadrado branco com os mesmos elementos (não mark Ink com margem branca).
