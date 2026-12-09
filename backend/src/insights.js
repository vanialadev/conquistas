// Conquistas perdíveis e de multiplayer (curadoria), tempo estimado para completar, "procurar parceiro" e diário por jogo.
// Registrado dentro das rotas com login (request.account).
import { dayOf } from './community.js';
import { titleKey } from './games.js';
import { levelOf, notify, XP, xpOf } from './progress.js';

/** Com menos jogadores que isso, o app não mostra estimativa em vez de chutar. */
export const MIN_SAMPLES = 5;
/** Intervalos menores que isso são sincronização em massa, não tempo de jogo. */
const MIN_MINUTES = 10;
const CAPTURE_PER_SYNC = 5;
const PENDING_LIMIT = 10;
const PARTNER_FRIENDS = 10;
export const KINDS = ['MISSABLE', 'MULTIPLAYER'];

const idParam = { type: 'object', properties: { id: { type: 'integer', minimum: 1, maximum: 2147483647 } } };

const plural = (count, one, many) => `${count} ${count === 1 ? one : many}`;

/** "cerca de 12 h" até dois dias; depois, em dias. */
export function durationText(minutes) {
  const hours = minutes / 60;
  if (hours < 1) return 'menos de 1 h';
  if (hours < 48) return `cerca de ${Math.round(hours)} h`;
  return `cerca de ${plural(Math.round(hours / 24), 'dia', 'dias')}`;
}

const estimateOf = (median, sample) => ({
  minutes: Math.round(median),
  sample,
  text: durationText(median),
  basis: `baseado em ${plural(sample, 'jogador', 'jogadores')}`,
});

/** Guarda o tempo entre a primeira e a última conquista de um jogo completo. Sem datas, não guarda. */
export async function recordCompletion(db, userId, title, items) {
  const times = items.filter((item) => item.unlocked && item.unlockedAt).map((item) => Date.parse(item.unlockedAt)).filter(Number.isFinite);
  if (times.length < 2) return;
  const minutes = Math.round((Math.max(...times) - Math.min(...times)) / 60_000);
  if (minutes < MIN_MINUTES) return;
  await db.query(
    `INSERT INTO completion_times (user_id, game_key, minutes) VALUES ($1, $2, $3)
     ON CONFLICT (user_id, game_key) DO UPDATE SET minutes = $3`, [userId, titleKey(title), minutes]);
}

/** Depois de sincronizar, busca as datas de alguns jogos completos que ainda não entraram na estimativa. */
export async function captureCompletions(db, providers, userId, store, games, login) {
  const fetchList = providers.achievements?.[store];
  if (!fetchList) return;
  const { rows } = await db.query('SELECT game_key FROM completion_times WHERE user_id = $1', [userId]);
  const known = new Set(rows.map((row) => row.game_key));
  const pending = games.filter((game) => game.externalId && game.total > 0 && game.unlocked >= game.total && !known.has(titleKey(game.title)));
  for (const game of pending.slice(0, CAPTURE_PER_SYNC)) {
    try {
      await recordCompletion(db, userId, game.title, await fetchList(login, { externalId: game.externalId, service: game.service }));
    } catch {
      // Melhor esforço: a estimativa não pode derrubar a sincronização.
    }
  }
}

/** Marcações publicadas de um jogo. */
export async function flagsOf(db, title, kind) {
  const { rows } = await db.query(
    `SELECT achievement, achievement_key AS key, note, source FROM curated_flags
     WHERE game_key = $1 AND status = 'PUBLISHED' AND kind = $2 ORDER BY id`, [titleKey(title), kind]);
  return rows;
}

/** Marca cada conquista da lista e separa o que ainda vale avisar (as que a pessoa não tem). Sem lista, avisa de todas. */
export async function flagExtras(db, title, items) {
  const [missable, multiplayer] = [await flagsOf(db, title, 'MISSABLE'), await flagsOf(db, title, 'MULTIPLAYER')];
  const open = (flags) => flags
    .filter((flag) => !items || items.some((item) => !item.unlocked && titleKey(item.name) === flag.key))
    .map(({ achievement, note, source }) => ({ achievement, note, source }));
  const has = (flags, name) => flags.some((flag) => flag.key === titleKey(name));
  return {
    items: items?.map((item) => ({ ...item, missable: has(missable, item.name), multiplayer: has(multiplayer, item.name) })),
    alerts: open(missable),
    multiplayer: open(multiplayer),
  };
}

export function insightRoutes(app, { db, ownGame, friendsWith, listFor, entry }) {
  const limited = { rateLimit: { max: 20, timeWindow: '1 minute' } };

  async function estimateFor(title) {
    const { rows } = await db.query(
      `SELECT percentile_cont(0.5) WITHIN GROUP (ORDER BY minutes) AS median, count(*)::int AS sample
       FROM completion_times WHERE game_key = $1`, [titleKey(title)]);
    return rows[0].sample >= MIN_SAMPLES ? estimateOf(rows[0].median, rows[0].sample) : null;
  }

  const reviewOf = async (userId, title) => {
    const { rows } = await db.query('SELECT stars, comment FROM reviews WHERE user_id = $1 AND game_key = $2', [userId, titleKey(title)]);
    return rows[0] ?? null;
  };

  app.get('/games/:id/insights', { schema: { params: idParam } }, async ({ account, params }, reply) => {
    const game = await ownGame(account.id, params.id);
    if (!game) return reply.code(404).send({ error: 'Jogo não encontrado. Atualize a biblioteca.' });
    return { estimate: await estimateFor(game.title), review: await reviewOf(account.id, game.title) };
  });

  // Platinas rápidas: jogos que a pessoa ainda não completou, do mais curto ao mais longo, com o XP que rendem.
  app.get('/quick', {
    schema: { querystring: { type: 'object', properties: { hours: { type: 'integer', minimum: 1, maximum: 1000 } } } },
  }, async ({ account, query }) => {
    const { rows: games } = await db.query(
      `SELECT id, store, title, unlocked, total, image FROM games
       WHERE user_id = $1 AND NOT manual AND total > 0 AND unlocked < total`, [account.id]);
    const keys = [...new Set(games.map((game) => titleKey(game.title)))];
    const { rows: medians } = await db.query(
      `SELECT game_key, percentile_cont(0.5) WITHIN GROUP (ORDER BY minutes) AS median, count(*)::int AS sample
       FROM completion_times WHERE game_key = ANY($1::text[]) GROUP BY game_key HAVING count(*) >= $2`, [keys, MIN_SAMPLES]);
    const byKey = new Map(medians.map((row) => [row.game_key, estimateOf(row.median, row.sample)]));
    const items = games
      .map((game) => ({
        ...game,
        estimate: byKey.get(titleKey(game.title)),
        xp: (game.total - game.unlocked) * XP.achievement + XP.completed + (game.store === 'PLAYSTATION' ? XP.platinum : 0),
      }))
      .filter((game) => game.estimate && (!query.hours || game.estimate.minutes <= query.hours * 60))
      .sort((a, b) => a.estimate.minutes - b.estimate.minutes)
      .slice(0, 30);
    const level = levelOf(await xpOf(db, account.id));
    return { level: level.level, xpToNext: level.nextXp - level.xp, items };
  });

  // Amigos que têm o jogo na mesma loja e ainda não têm a conquista de multiplayer.
  app.get('/games/:id/partners', {
    config: limited,
    schema: { params: idParam, querystring: { type: 'object', required: ['achievement'], properties: { achievement: { type: 'string', maxLength: 200 } } } },
  }, async ({ account, params, query }, reply) => {
    const mine = await ownGame(account.id, params.id);
    if (!mine) return reply.code(404).send({ error: 'Jogo não encontrado. Atualize a biblioteca.' });
    const wanted = titleKey(query.achievement);
    if (!(await flagsOf(db, mine.title, 'MULTIPLAYER')).some((flag) => flag.key === wanted)) {
      return reply.code(404).send({ error: 'Essa conquista não está marcada como multiplayer.' });
    }
    const friends = [];
    let unchecked = 0;
    for (const row of [...(await friendsWith(account.id, mine)).values()].slice(0, PARTNER_FRIENDS)) {
      const list = await listFor(row.user_id, mine.store, row);
      if (!list) { unchecked += 1; continue; }
      if (list.some((item) => titleKey(item.name) === wanted && item.unlocked)) continue;
      friends.push(await entry(row));
    }
    return { friends, unchecked };
  });

  // Quem silenciou a pessoa não recebe o aviso. A resposta é a mesma, para não revelar o silêncio.
  app.post('/games/:id/partners/invite', {
    config: limited,
    schema: {
      params: idParam,
      body: { type: 'object', required: ['friendId', 'achievement'], properties: { friendId: idParam.properties.id, achievement: { type: 'string', maxLength: 200 } } },
    },
  }, async ({ account, params, body }, reply) => {
    const mine = await ownGame(account.id, params.id);
    const friend = mine && (await friendsWith(account.id, mine)).get(body.friendId);
    if (!friend) return reply.code(404).send({ error: 'Não achei esse jogo na conta do amigo.' });
    const flag = (await flagsOf(db, mine.title, 'MULTIPLAYER')).find((item) => item.key === titleKey(body.achievement));
    if (!flag) return reply.code(404).send({ error: 'Essa conquista não está marcada como multiplayer.' });
    const { rows: muted } = await db.query('SELECT 1 FROM friend_mutes WHERE user_id = $1 AND friend_id = $2', [body.friendId, account.id]);
    if (!muted.length) {
      const name = (await db.query('SELECT coalesce(nullif(nickname, \'\'), name) AS name FROM users WHERE id = $1', [account.id])).rows[0].name;
      await notify(db, body.friendId, 'PARTNER', `${name} quer jogar ${mine.title} com você para desbloquear "${flag.achievement}".`,
        `partner:${account.id}:${dayOf(new Date())}:${titleKey(mine.title)}:${flag.key}`);
    }
    return reply.code(204).send();
  });

  // Sugestão da comunidade: só quem tem o jogo sugere, e nada aparece para os outros antes da revisão.
  app.post('/flags/suggest', {
    config: limited,
    schema: {
      body: {
        type: 'object',
        required: ['gameId', 'kind', 'achievement', 'source'],
        properties: {
          gameId: idParam.properties.id,
          kind: { type: 'string', enum: KINDS },
          achievement: { type: 'string', pattern: '\\S', maxLength: 150 },
          note: { type: 'string', maxLength: 200 },
          source: { type: 'string', pattern: '\\S', maxLength: 200 },
        },
      },
    },
  }, async ({ account, body }, reply) => {
    const game = await ownGame(account.id, body.gameId);
    if (!game) return reply.code(404).send({ error: 'Jogo não encontrado. Atualize a biblioteca.' });
    const note = (body.note ?? '').trim();
    if (body.kind === 'MISSABLE' && !note) return reply.code(400).send({ error: 'Diga a partir de que ponto ela fica impossível.' });
    const { rows: pending } = await db.query("SELECT count(*)::int AS total FROM curated_flags WHERE suggested_by = $1 AND status = 'PENDING'", [account.id]);
    if (pending[0].total >= PENDING_LIMIT) return reply.code(429).send({ error: `Você já tem ${PENDING_LIMIT} sugestões esperando revisão.` });
    const { rows } = await db.query(
      `INSERT INTO curated_flags (game_key, game_title, kind, achievement, achievement_key, note, source, suggested_by)
       VALUES ($1, $2, $3, $4, $5, $6, $7, $8) ON CONFLICT (game_key, kind, achievement_key) DO NOTHING RETURNING id`,
      [titleKey(game.title), game.title, body.kind, body.achievement.trim(), titleKey(body.achievement), note, body.source.trim(), account.id]);
    if (!rows.length) return reply.code(409).send({ error: 'Essa conquista já foi marcada ou sugerida.' });
    return reply.code(201).send({ status: 'PENDING' });
  });

  // Diário: uma nota e um comentário por jogo, só da própria pessoa.
  app.put('/games/:id/review', {
    schema: {
      params: idParam,
      body: { type: 'object', required: ['stars'], properties: { stars: { type: 'integer', minimum: 0, maximum: 5 }, comment: { type: 'string', maxLength: 280 } } },
    },
  }, async ({ account, params, body }, reply) => {
    const game = await ownGame(account.id, params.id);
    if (!game) return reply.code(404).send({ error: 'Jogo não encontrado. Atualize a biblioteca.' });
    const comment = (body.comment ?? '').trim();
    await db.query(
      `INSERT INTO reviews (user_id, game_key, title, stars, comment) VALUES ($1, $2, $3, $4, $5)
       ON CONFLICT (user_id, game_key) DO UPDATE SET stars = $4, comment = $5, title = $3, updated_at = now()`,
      [account.id, titleKey(game.title), game.title, body.stars, comment]);
    return { stars: body.stars, comment };
  });

  app.delete('/games/:id/review', { schema: { params: idParam } }, async ({ account, params }, reply) => {
    const game = await ownGame(account.id, params.id);
    if (game) await db.query('DELETE FROM reviews WHERE user_id = $1 AND game_key = $2', [account.id, titleKey(game.title)]);
    return reply.code(204).send();
  });

  app.get('/diary', async ({ account }) => {
    const { rows } = await db.query(
      `SELECT r.title, r.stars, r.comment, to_char(r.updated_at AT TIME ZONE 'America/Sao_Paulo', 'YYYY-MM-DD') AS day,
              (SELECT g.image FROM games g WHERE g.user_id = r.user_id AND g.image <> '' AND lower(g.title) = lower(r.title) LIMIT 1) AS image
       FROM reviews r WHERE r.user_id = $1 ORDER BY r.updated_at DESC LIMIT 200`, [account.id]);
    return rows.map((row) => ({ ...row, image: row.image ?? '' }));
  });
}
