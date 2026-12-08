import { parseTrophyNx, ProviderError } from './providers.js';
import { ONLINE_STORES, STORES } from './stores.js';

const storeParam = (stores) => ({ type: 'object', properties: { store: { type: 'string', enum: stores } } });
const limited = { rateLimit: { max: 20, timeWindow: '1 minute' } };

/** Rotas que exigem login: conta, conexões e conquistas. */
export async function libraryRoutes(app, { db, vault, providers }) {
  app.addHook('onRequest', async (request, reply) => {
    try {
      await request.jwtVerify();
    } catch {
      return reply.code(401).send({ error: 'Entre na sua conta de novo.' });
    }
    const { rows } = await db.query('SELECT id, name, email, token_version FROM users WHERE id = $1', [Number(request.user.sub)]);
    if (rows[0]?.token_version !== request.user.v) return reply.code(401).send({ error: 'Entre na sua conta de novo.' });
    request.account = rows[0];
  });

  async function connections(userId) {
    const { rows: connected } = await db.query('SELECT store FROM connections WHERE user_id = $1', [userId]);
    const { rows: totals } = await db.query(
      `SELECT store, sum(unlocked)::int AS achievements, (count(*) FILTER (WHERE platinum))::int AS platinums
       FROM games WHERE user_id = $1 GROUP BY store`,
      [userId],
    );
    return STORES.map((store) => {
      const total = totals.find((row) => row.store === store);
      return {
        store,
        connected: connected.some((row) => row.store === store),
        achievements: total?.achievements ?? 0,
        platinums: total?.platinums ?? 0,
      };
    });
  }

  const summary = async (userId, store) => (await connections(userId)).find((item) => item.store === store);

  const saveConnection = (tx, userId, store, credential, username) =>
    tx.query(
      `INSERT INTO connections (user_id, store, credential_enc, username) VALUES ($1, $2, $3, $4)
       ON CONFLICT (user_id, store) DO UPDATE SET credential_enc = $3, username = $4, connected_at = now()`,
      [userId, store, vault.encrypt(credential), username],
    );

  const insertGame = (tx, userId, store, game, manual) =>
    tx.query('INSERT INTO games (user_id, store, title, unlocked, total, platinum, manual) VALUES ($1, $2, $3, $4, $5, $6, $7)',
      [userId, store, game.title, game.unlocked, game.total, game.platinum, manual]);

  /** Troca os jogos sincronizados de uma loja, mantendo os preenchidos à mão. */
  const replaceGames = (userId, store, games, credential, username = '') =>
    db.tx(async (tx) => {
      await saveConnection(tx, userId, store, credential, username);
      await tx.query('DELETE FROM games WHERE user_id = $1 AND store = $2 AND NOT manual', [userId, store]);
      for (const game of games) await insertGame(tx, userId, store, game, false);
    });

  // 422 e não 401: erro na chave da loja não pode derrubar o login no app.
  app.setErrorHandler((error, request, reply) => {
    if (error instanceof ProviderError) return reply.code(422).send({ error: error.message });
    throw error;
  });

  app.get('/me', async ({ account }) => ({ name: account.name, email: account.email }));

  // LGPD: excluir a conta apaga tokens e jogos junto (ON DELETE CASCADE).
  app.delete('/me', async ({ account }, reply) => {
    await db.query('DELETE FROM users WHERE id = $1', [account.id]);
    return reply.code(204).send();
  });

  app.get('/connections', async ({ account }) => connections(account.id));

  app.post('/connections/:store', {
    config: limited,
    schema: {
      params: storeParam(ONLINE_STORES),
      body: {
        type: 'object',
        required: ['credential'],
        properties: { credential: { type: 'string', pattern: '\\S', maxLength: 4000 }, username: { type: 'string', maxLength: 100 } },
      },
    },
  }, async ({ account, params: { store }, body }) => {
    const login = { credential: body.credential.trim(), username: body.username?.trim() ?? '' };
    // Só grava se a loja aceitar a chave.
    const games = await providers[store](login);
    await replaceGames(account.id, store, games, login.credential, login.username);
    return summary(account.id, store);
  });

  app.post('/connections/:store/sync', { config: limited, schema: { params: storeParam(ONLINE_STORES) } },
    async ({ account, params: { store } }, reply) => {
      const { rows } = await db.query('SELECT credential_enc, username FROM connections WHERE user_id = $1 AND store = $2', [account.id, store]);
      if (!rows.length) return reply.code(404).send({ error: 'Essa loja não está conectada.' });
      const credential = vault.decrypt(rows[0].credential_enc);
      const games = await providers[store]({ credential, username: rows[0].username });
      await replaceGames(account.id, store, games, credential, rows[0].username);
      return summary(account.id, store);
    });

  app.delete('/connections/:store', { schema: { params: storeParam(STORES) } }, async ({ account, params: { store } }, reply) => {
    await db.tx(async (tx) => {
      await tx.query('DELETE FROM connections WHERE user_id = $1 AND store = $2', [account.id, store]);
      await tx.query('DELETE FROM games WHERE user_id = $1 AND store = $2', [account.id, store]);
    });
    return reply.code(204).send();
  });

  app.post('/import/switch', {
    bodyLimit: 2 * 1024 * 1024,
    config: limited,
    schema: { body: { type: 'object', required: ['content'], properties: { content: { type: 'string', minLength: 1 } } } },
  }, async ({ account, body }) => {
    await replaceGames(account.id, 'NINTENDO', parseTrophyNx(body.content), 'arquivo');
    return summary(account.id, 'NINTENDO');
  });

  app.post('/games/manual', {
    schema: {
      body: {
        type: 'object',
        required: ['title', 'unlocked', 'total'],
        properties: {
          title: { type: 'string', pattern: '\\S', maxLength: 120 },
          unlocked: { type: 'integer', minimum: 0, maximum: 100000 },
          total: { type: 'integer', minimum: 1, maximum: 100000 },
        },
      },
    },
  }, async ({ account, body }, reply) => {
    if (body.unlocked > body.total) return reply.code(400).send({ error: 'Desbloqueadas não pode passar do total.' });
    await db.tx(async (tx) => {
      await saveConnection(tx, account.id, 'NINTENDO', 'manual', '');
      await insertGame(tx, account.id, 'NINTENDO', { ...body, title: body.title.trim(), platinum: body.unlocked === body.total }, true);
    });
    return summary(account.id, 'NINTENDO');
  });

  app.get('/achievements/:store', { schema: { params: storeParam(STORES) } }, async ({ account, params: { store } }) => {
    const { rows } = await db.query('SELECT title, unlocked, total FROM games WHERE user_id = $1 AND store = $2 ORDER BY id', [account.id, store]);
    return rows;
  });
}
