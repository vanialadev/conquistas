import { communityRoutes, recordPlay } from './community.js';
import { captureCompletions, flagExtras, insightRoutes, recordCompletion } from './insights.js';
import { pushRoutes } from './push.js';
import { groupLibrary, scoreText, titleKey } from './games.js';
import { displayName, recordSync, progressRoutes, refreshProgress, snapshot } from './progress.js';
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
    // Quem usa o app não é deslogado: um token com mais de um dia ganha um novo, válido por mais 30 dias.
    if (Date.now() / 1000 - request.user.iat > 86_400) {
      reply.header('x-token', app.jwt.sign({ sub: String(rows[0].id), v: rows[0].token_version }));
    }
  });

  async function connections(userId) {
    const { rows: connected } = await db.query('SELECT store, score FROM connections WHERE user_id = $1', [userId]);
    const { rows: totals } = await db.query(
      `SELECT store, sum(unlocked)::int AS achievements, (count(*) FILTER (WHERE platinum))::int AS platinums
       FROM games WHERE user_id = $1 GROUP BY store`,
      [userId],
    );
    return STORES.map((store) => {
      const total = totals.find((row) => row.store === store);
      const own = connected.find((row) => row.store === store);
      const score = scoreText(store, own?.score ? JSON.parse(own.score) : null);
      return {
        store,
        connected: Boolean(own),
        ...(score && { score }),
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
    tx.query(
      `INSERT INTO games (user_id, store, title, unlocked, total, platinum, manual, external_id, service, image, last_played)
       VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9, $10, $11)`,
      [userId, store, game.title, game.unlocked, game.total, game.platinum, manual,
        game.externalId ?? '', game.service ?? '', game.image ?? '', game.lastPlayed ?? null]);

  /** Troca os jogos sincronizados de uma loja, mantendo os preenchidos à mão. */
  const replaceGames = async (userId, store, games, credential, username = '') => {
    await db.tx(async (tx) => {
      const { rows: before } = await tx.query(
        'SELECT title, external_id, unlocked, total FROM games WHERE user_id = $1 AND store = $2 AND NOT manual', [userId, store]);
      await recordSync(tx, userId, store, before, games);
      await saveConnection(tx, userId, store, credential, username);
      await tx.query('DELETE FROM games WHERE user_id = $1 AND store = $2 AND NOT manual', [userId, store]);
      for (const game of games) {
        await insertGame(tx, userId, store, game, false);
        await recordPlay(tx, userId, store, game.title, game.lastPlayed);
      }
      // Só algumas lojas informam tempo e últimas partidas (hoje, a PlayStation).
      for (const session of games.sessions ?? []) await recordPlay(tx, userId, store, session.title, session.lastPlayed);
      await tx.query('UPDATE connections SET play_minutes = $3 WHERE user_id = $1 AND store = $2', [userId, store, games.playMinutes ?? null]);
      // Sem pontuação nova (a loja falhou nesse extra), fica a anterior.
      if (games.score) {
        await tx.query('UPDATE connections SET score = $3 WHERE user_id = $1 AND store = $2', [userId, store, JSON.stringify(games.score)]);
      }
    });
    await snapshot(db, userId, store);
    await refreshProgress(db, userId);
    await captureCompletions(db, providers, userId, store, games, { credential, username });
  };

  // 422 e não 401: erro na chave da loja não pode derrubar o login no app.
  app.setErrorHandler((error, request, reply) => {
    if (error instanceof ProviderError) return reply.code(422).send({ error: error.message });
    throw error;
  });

  async function profile(id) {
    const { rows } = await db.query('SELECT name, email, nickname, avatar, photo FROM users WHERE id = $1', [id]);
    return rows[0];
  }

  app.get('/me', async ({ account }) => profile(account.id));

  // A foto chega já reduzida pelo app, em JPEG/base64. Sem o campo, a atual é mantida; vazio apaga.
  app.put('/me', {
    bodyLimit: 300 * 1024,
    config: limited,
    schema: {
      body: {
        type: 'object',
        required: ['name', 'nickname', 'avatar'],
        properties: {
          name: { type: 'string', pattern: '\\S', maxLength: 80 },
          nickname: { type: 'string', maxLength: 30 },
          avatar: { type: 'string', pattern: '^[a-z0-9_]{0,40}$' },
          photo: { type: 'string', pattern: '^(/9j/[A-Za-z0-9+/]+={0,2})?$', maxLength: 200000 },
        },
      },
    },
  }, async ({ account, body }) => {
    await db.query('UPDATE users SET name = $2, nickname = $3, avatar = $4, photo = COALESCE($5, photo) WHERE id = $1',
      [account.id, body.name.trim(), body.nickname.trim(), body.avatar, body.photo ?? null]);
    return profile(account.id);
  });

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
      await tx.query('DELETE FROM game_marks WHERE user_id = $1 AND store = $2', [account.id, store]);
      await tx.query('DELETE FROM play_days WHERE user_id = $1 AND store = $2', [account.id, store]);
      await tx.query('DELETE FROM score_history WHERE user_id = $1 AND store = $2', [account.id, store]);
      await tx.query('DELETE FROM events WHERE user_id = $1 AND store = $2', [account.id, store]);
      await tx.query('DELETE FROM goals WHERE user_id = $1 AND store = $2 AND completed_at IS NULL', [account.id, store]);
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

  const idParam = { type: 'object', properties: { id: { type: 'integer', minimum: 1, maximum: 2147483647 } } };

  async function ownGame(userId, id) {
    const { rows } = await db.query('SELECT store, title, external_id, service, unlocked, total FROM games WHERE id = $1 AND user_id = $2', [id, userId]);
    return rows[0];
  }

  // Biblioteca: o mesmo jogo em várias plataformas vira um item só, com uma cópia por plataforma.
  app.get('/library', async ({ account }) => {
    const { rows } = await db.query(
      `SELECT g.id, g.store, g.title, g.unlocked, g.total, g.image, g.last_played, m.status AS mark
       FROM games g LEFT JOIN game_marks m ON m.user_id = g.user_id AND m.store = g.store AND m.title = g.title
       WHERE g.user_id = $1 ORDER BY g.last_played DESC NULLS LAST, g.id`,
      [account.id],
    );
    return groupLibrary(rows);
  });

  app.put('/games/:id/status', {
    schema: {
      params: idParam,
      body: { type: 'object', required: ['status'], properties: { status: { type: 'string', enum: ['AUTO', 'PLAYING', 'STOPPED', 'NEVER'] } } },
    },
  }, async ({ account, params, body }, reply) => {
    const found = await ownGame(account.id, params.id);
    if (!found) return reply.code(404).send({ error: 'Jogo não encontrado. Atualize a biblioteca.' });
    const key = [account.id, found.store, found.title];
    if (body.status === 'AUTO') {
      await db.query('DELETE FROM game_marks WHERE user_id = $1 AND store = $2 AND title = $3', key);
    } else {
      await db.query(
        `INSERT INTO game_marks (user_id, store, title, status) VALUES ($1, $2, $3, $4)
         ON CONFLICT (user_id, store, title) DO UPDATE SET status = $4`,
        [...key, body.status],
      );
    }
    return reply.code(204).send();
  });

  // A lista de conquistas é buscada na plataforma só quando a tela abre.
  app.get('/games/:id/achievements', { config: limited, schema: { params: idParam } }, async ({ account, params }, reply) => {
    const found = await ownGame(account.id, params.id);
    if (!found) return reply.code(404).send({ error: 'Jogo não encontrado. Atualize a biblioteca.' });
    const without = async (note) => {
      const { alerts, multiplayer } = await flagExtras(db, found.title, null);
      return { items: [], note, alerts, multiplayer };
    };
    if (found.store === 'NINTENDO') return without('O TrophyNX informa só a contagem, não a lista de conquistas.');
    const { rows } = await db.query('SELECT credential_enc, username FROM connections WHERE user_id = $1 AND store = $2', [account.id, found.store]);
    if (!rows.length || !found.external_id) return without('Atualize essa conta para carregar as conquistas.');
    const login = { credential: vault.decrypt(rows[0].credential_enc), username: rows[0].username };
    const items = await providers.achievements[found.store](login, { externalId: found.external_id, service: found.service });
    // As datas de desbloqueio também contam como dias jogados no calendário.
    for (const item of items) await recordPlay(db, account.id, found.store, found.title, item.unlockedAt);
    if (found.total > 0 && found.unlocked >= found.total) await recordCompletion(db, account.id, found.title, items);
    return { ...(await flagExtras(db, found.title, items)), note: null };
  });

  // Comparar um jogo com amigos que o têm na mesma loja.
  async function friendsWith(userId, mine) {
    const { rows } = await db.query(
      `SELECT g.user_id, g.title, g.unlocked, g.total, g.external_id, g.service, u.avatar, u.photo
       FROM games g JOIN users u ON u.id = g.user_id
       WHERE g.store = $2 AND g.user_id IN (
         SELECT CASE WHEN requester_id = $1 THEN addressee_id ELSE requester_id END
         FROM friendships WHERE accepted AND (requester_id = $1 OR addressee_id = $1))
       ORDER BY g.unlocked DESC`, [userId, mine.store]);
    const key = titleKey(mine.title);
    const found = new Map();
    for (const row of rows) if (titleKey(row.title) === key && !found.has(row.user_id)) found.set(row.user_id, row);
    return found;
  }

  const entry = async (row) => ({
    id: row.user_id,
    name: await displayName(db, row.user_id),
    avatar: row.avatar,
    photo: row.avatar === 'photo' ? row.photo : '',
    unlocked: row.unlocked,
    total: row.total,
  });

  app.get('/games/:id/compare', { schema: { params: idParam } }, async ({ account, params }, reply) => {
    const mine = await ownGame(account.id, params.id);
    if (!mine) return reply.code(404).send({ error: 'Jogo não encontrado. Atualize a biblioteca.' });
    const friends = [];
    for (const row of (await friendsWith(account.id, mine)).values()) friends.push(await entry(row));
    return friends;
  });

  /** Lista de conquistas de alguém, com a chave da própria pessoa. null quando não dá para buscar. */
  async function listFor(userId, store, game) {
    const { rows } = await db.query('SELECT credential_enc, username FROM connections WHERE user_id = $1 AND store = $2', [userId, store]);
    if (!rows.length || !game.external_id) return null;
    try {
      return await providers.achievements[store](
        { credential: vault.decrypt(rows[0].credential_enc), username: rows[0].username },
        { externalId: game.external_id, service: game.service });
    } catch (error) {
      if (error instanceof ProviderError) return null;
      throw error;
    }
  }

  app.get('/games/:id/compare/:friendId', {
    config: limited,
    schema: { params: { type: 'object', properties: { id: idParam.properties.id, friendId: idParam.properties.id } } },
  }, async ({ account, params }, reply) => {
    const mine = await ownGame(account.id, params.id);
    const theirs = mine && (await friendsWith(account.id, mine)).get(params.friendId);
    if (!theirs) return reply.code(404).send({ error: 'Não achei esse jogo na conta do amigo.' });
    const friend = await entry(theirs);
    if (mine.store === 'NINTENDO') return { friend, items: [], note: 'O TrophyNX informa só a contagem, não a lista de conquistas.' };
    const [my, other] = [await listFor(account.id, mine.store, mine), await listFor(theirs.user_id, mine.store, theirs)];
    if (!my || !other) return { friend, items: [], note: 'Não deu para buscar a lista agora. Compare pela contagem.' };
    const done = new Set(other.filter((item) => item.unlocked).map((item) => item.name));
    return {
      friend,
      items: my.map((item) => ({ name: item.name, image: item.image, mine: item.unlocked, theirs: done.has(item.name) })),
      note: null,
    };
  });

  async function wishlist(userId) {
    const { rows } = await db.query('SELECT id, store, title FROM wishlist WHERE user_id = $1 ORDER BY id DESC', [userId]);
    const { rows: covers } = await db.query("SELECT title, image FROM games WHERE user_id = $1 AND image <> ''", [userId]);
    const images = new Map(covers.map((row) => [titleKey(row.title), row.image]));
    return rows.map((row) => ({ ...row, image: images.get(titleKey(row.title)) ?? '' }));
  }

  app.get('/wishlist', async ({ account }) => wishlist(account.id));

  app.post('/wishlist', {
    schema: {
      body: {
        type: 'object',
        required: ['title', 'store'],
        properties: { title: { type: 'string', pattern: '\\S', maxLength: 120 }, store: { type: 'string', enum: STORES } },
      },
    },
  }, async ({ account, body }, reply) => {
    const current = await wishlist(account.id);
    if (current.some((item) => item.store === body.store && titleKey(item.title) === titleKey(body.title))) {
      return reply.code(409).send({ error: 'Esse jogo já está na lista.' });
    }
    if (current.length >= 500) return reply.code(400).send({ error: 'A lista chegou ao limite de 500 jogos.' });
    await db.query('INSERT INTO wishlist (user_id, store, title) VALUES ($1, $2, $3)', [account.id, body.store, body.title.trim()]);
    return reply.code(201).send(await wishlist(account.id));
  });

  app.delete('/wishlist/:id', { schema: { params: idParam } }, async ({ account, params }, reply) => {
    await db.query('DELETE FROM wishlist WHERE id = $1 AND user_id = $2', [params.id, account.id]);
    return reply.code(204).send();
  });

  app.get('/achievements/:store', { schema: { params: storeParam(STORES) } }, async ({ account, params: { store } }) => {
    const { rows } = await db.query('SELECT title, unlocked, total FROM games WHERE user_id = $1 AND store = $2 ORDER BY id', [account.id, store]);
    return rows;
  });

  insightRoutes(app, { db, ownGame, friendsWith, listFor, entry });
  communityRoutes(app, { db });
  progressRoutes(app, { db });
  pushRoutes(app, { db });
}
