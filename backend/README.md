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

Fora `/health`, `/privacidade`, `/auth/*` e `/reset`, tudo exige `Authorization: Bearer <token>`.

## Publicar de graça (Render + Neon + Brevo)

1. Neon: crie um projeto e copie a connection string.
2. Brevo: confirme um remetente e gere uma chave SMTP.
3. Render: New > Blueprint, aponte para o repositório (`render.yaml` na raiz) e preencha `DATABASE_URL`, `SMTP_URL` e `MAIL_FROM`.
4. No app, use o endereço `https://....onrender.com`:
   - Android: `./gradlew :app:assembleDebug -PapiUrl=https://....onrender.com`
   - iOS: ajuste `API_URL` nos Build Settings.

Para rodar os testes num PostgreSQL de verdade: `TEST_DATABASE_URL=postgres://... npm test`.
