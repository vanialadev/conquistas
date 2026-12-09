# Curadoria de conquistas

`curadoria.json` é lido quando o servidor liga e as marcações entram já publicadas.
Cada item:

```json
{
  "game": "Nome do jogo",
  "kind": "MISSABLE",
  "achievement": "Nome exato da conquista",
  "note": "Ponto sem retorno (ex.: antes do capítulo 5)",
  "source": "De onde saiu a informação (guia, wiki, link)"
}
```

- `kind` é `MISSABLE` (pode ficar impossível) ou `MULTIPLAYER` (exige mais de um jogador).
- `"status": "PENDING"` (opcional) carrega o item só para revisão no `/admin`; sem isso ele já entra publicado. Decisões tomadas no `/admin` nunca são desfeitas ao reiniciar.
- Só entra com fonte: o app mostra de onde veio a informação.
- Para revisar sugestões da comunidade e adicionar uma a uma, use `/admin` (precisa de `ADMIN_TOKEN`).
