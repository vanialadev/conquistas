# Backend do Conquistas

```sh
npm install
npm run setup   # cria o .env com chaves aleatórias
npm run dev     # http://localhost:3000
npm test
```

| Rota | O que faz |
|---|---|
| `POST /auth/register` `{name,email,password}` | cria a conta e devolve `{name,email,token}` |
| `POST /auth/login` `{email,password}` | devolve `{name,email,token}` |
| `POST /auth/forgot` `{email}` | envia o link de recuperação (30 min) |
| `GET /reset` · `POST /auth/reset` `{token,password}` | página e troca da senha |
| `GET /me` · `DELETE /me` | perfil · exclui tudo |
| `PUT /me` `{name,nickname,avatar,photo?}` | edita o perfil (foto em JPEG/base64, já reduzida) |
| `GET /connections` | status das 4 lojas |
| `POST /connections/:store` `{credential,username?}` | conecta Xbox, PlayStation ou RetroArch |
| `POST /connections/:store/sync` | busca de novo na loja |
| `POST /import/switch` `{content}` | importa o `log.txt` ou `unlocks.json` do TrophyNX |
| `DELETE /connections/:store` | desconecta |
| `POST /games/manual` `{title,unlocked,total}` | jogo do Switch preenchido à mão |
| `GET /achievements/:store` | lista de jogos |
| `GET /library` | jogos agrupados por nome, com uma cópia por plataforma e o status |
| `PUT /games/:id/status` `{status}` | marca `PLAYING`, `STOPPED`, `NEVER` ou volta para `AUTO` |
| `GET /games/:id/achievements` | conquistas do jogo, buscadas na plataforma |
| `GET /calendar?month=AAAA-MM` · `POST /games/:id/played` | dias jogados · marca hoje |
| `GET /friends` · `POST /friends` `{code}` · `POST /friends/:id/accept` · `DELETE /friends/:id` | código, amigos e convites |
| `GET /friends/:id` · `GET /ranking` | perfil do amigo · números para o ranking |
| `GET /wishlist` · `POST /wishlist` `{title,store}` · `DELETE /wishlist/:id` | lista de desejos |
| `GET /progress` | nível, título, XP, sequência, missões do dia e avisos não lidos |
| `GET /goals` · `POST /goals` `{gameId,days}` · `DELETE /goals/:id` | metas para completar um jogo |
| `GET /notifications` · `POST /notifications/read` | central de notificações |
| `GET /games/:id/achievements` | lista de conquistas, com `alerts` (perdíveis ainda abertas) e `multiplayer`; cada item traz `missable`/`multiplayer` |
| `GET /games/:id/insights` | tempo estimado (`null` com menos de 5 jogadores) e o seu diário do jogo |
| `GET /quick?hours=` | platinas rápidas: jogos que faltam, do mais curto ao mais longo, com o XP |
| `GET /games/:id/partners?achievement=` · `POST /games/:id/partners/invite` | amigos sem a conquista de multiplayer e o convite (silenciados não recebem) |
| `POST /flags/suggest` | sugere conquista perdível/multiplayer; só publica depois da revisão |
| `PUT·DELETE /games/:id/review` · `GET /diary` | diário por jogo (privado) |
| `/admin` | revisão da curadoria; só existe com `ADMIN_TOKEN`. Dados iniciais em `data/curadoria.json` |
| `GET /feed` · `PUT /feed/:id/reaction` `{reaction}` | mural dos amigos (`TROPHY`, `FIRE`, `CLAP` ou vazio) |
| `GET /recap?period=AAAA-MM` ou `AAAA` | retrospectiva |
| `POST /auth/social` `{idToken}` | entra (ou cria a conta) com o login Google/Apple do Firebase; precisa de `FIREBASE_SERVICE_ACCOUNT` |
| `PUT /devices` `{token, platform}` · `DELETE /devices` `{token}` | registra/remove o aparelho para push |
| `POST /connections/STEAM` `{credential: link ou ID do perfil}` | conecta a Steam; precisa de `STEAM_API_KEY` no servidor |
| `GET /suggestions` | o que jogar agora (mais perto de 100%) |
| `GET /evolution` | histórico diário de cada loja, para o gráfico |
| `GET /games/:id/compare` · `GET /games/:id/compare/:friendId` | quem mais tem o jogo · conquista por conquista |
| `PUT /friends/:id/notify` `{on}` | liga ou desliga o aviso de conquistas desse amigo |

## Níveis e pontos

| O que | XP |
|---|---|
| conquista desbloqueada | 10 |
| jogo 100% | 200 |
| platina | 100 |
| dia jogado | 15 |
| meta cumprida | 300 |
| missões do dia: abrir o app · registrar partida · desbloquear conquista | 20 · 40 · 60 |

Chegar ao nível `n` pede `50·n·(n−1)` pontos. Títulos: Novato (1), Explorador (5), Caçador (10), Veterano (20), Mestre (35) e Lenda (50). Jogos preenchidos à mão não pontuam. Os valores estão no começo de `src/progress.js`.

Fora `/health`, `/privacidade`, `/auth/*` e `/reset`, tudo exige `Authorization: Bearer <token>`.

## Publicar de graça (Render + Neon + Brevo)

1. Neon: crie um projeto e copie a connection string.
2. Brevo: confirme um remetente e gere uma chave SMTP.
3. Opcional: `STEAM_API_KEY` (Steam) e `FIREBASE_SERVICE_ACCOUNT` (push e login Google/Apple). Este último é o JSON da chave de serviço do Firebase, puro ou em base64 (`base64 -i chave.json | pbcopy`).
4. Render: New > Blueprint, aponte para o repositório (`render.yaml` na raiz) e preencha `DATABASE_URL`, `SMTP_URL` e `MAIL_FROM`.
4. No app, use o endereço `https://....onrender.com`:
   - Android: `./gradlew :app:assembleDebug -PapiUrl=https://....onrender.com`
   - iOS: ajuste `API_URL` nos Build Settings.

Para rodar os testes num PostgreSQL de verdade: `TEST_DATABASE_URL=postgres://... npm test`.
