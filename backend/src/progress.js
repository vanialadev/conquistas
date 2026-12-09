// Níveis, missões diárias, metas, notificações, mural, retrospectiva e sugestões.
// Registrado dentro das rotas com login (request.account).
import { dayOf } from './community.js';
import { gameStatus, titleKey } from './games.js';
import { STORES } from './stores.js';

// Quanto vale cada coisa. Jogos preenchidos à mão não pontuam, para ninguém inventar XP.
export const XP = { achievement: 10, completed: 200, platinum: 100, playDay: 15, goal: 300 };

// Nível em que cada título começa.
const TITLES = [[1, 'Novato'], [5, 'Explorador'], [10, 'Caçador'], [20, 'Veterano'], [35, 'Mestre'], [50, 'Lenda']];

const QUESTS = [
  { id: 'OPEN', name: 'Dê as caras: abra o app', xp: 20 },
  { id: 'PLAY', name: 'Jogue algo e registre a partida', xp: 40 },
  { id: 'UNLOCK', name: 'Desbloqueie uma conquista e sincronize', xp: 60 },
];

const GOAL_LIMIT = 10;
const INACTIVE_DAYS = 3;
const DUE_DAYS = 3;
export const REACTIONS = ['TROPHY', 'FIRE', 'CLAP'];

/** Para chegar ao nível n são precisos 50·n·(n−1) pontos: cada nível pede 100 a mais que o anterior. */
export const xpForLevel = (level) => 50 * level * (level - 1);

export function levelOf(xp) {
  const level = Math.floor((1 + Math.sqrt(1 + (4 * xp) / 50)) / 2);
  const title = TITLES.findLast(([from]) => level >= from)[1];
  return { level, title, xp, levelXp: xpForLevel(level), nextXp: xpForLevel(level + 1) };
}

const addDays = (day, amount) => new Date(Date.parse(`${day}T00:00:00Z`) + amount * 86_400_000).toISOString().slice(0, 10);
const daysBetween = (from, to) => Math.round((Date.parse(`${to}T00:00:00Z`) - Date.parse(`${from}T00:00:00Z`)) / 86_400_000);

export async function displayName(db, userId) {
  const { rows } = await db.query('SELECT name, nickname FROM users WHERE id = $1', [userId]);
  return rows[0].nickname || rows[0].name;
}

/** Com `dedupe`, a mesma notificação não é repetida. */
let pusher = null;
/** Liga o envio de push (ou desliga, com null). Chamado pelo buildApp. */
export const setPusher = (send) => { pusher = send; };

export async function notify(db, userId, type, message, dedupe = null) {
  const { rows } = await db.query(
    'INSERT INTO notifications (user_id, type, message, dedupe) VALUES ($1, $2, $3, $4) ON CONFLICT (user_id, dedupe) DO NOTHING RETURNING id',
    [userId, type, message, dedupe]);
  // Só notificações novas viram push; sem esperar, para não atrasar quem chamou.
  if (rows.length && pusher) void pusher(userId, message);
}

const addEvent = (db, userId, type, { store = '', title = '', amount = 0 } = {}) =>
  db.query('INSERT INTO events (user_id, type, store, title, amount, day) VALUES ($1, $2, $3, $4, $5, $6)',
    [userId, type, store, title, amount, dayOf(new Date())]);

const FRIENDS = `SELECT CASE WHEN requester_id = $1 THEN addressee_id ELSE requester_id END AS id
  FROM friendships WHERE accepted AND (requester_id = $1 OR addressee_id = $1)`;

/** Avisa os amigos que não silenciaram a pessoa. Uma vez por jogo por dia. */
async function tellFriends(db, userId, title, amount) {
  const { rows } = await db.query(
    `SELECT f.id FROM (${FRIENDS}) f WHERE NOT EXISTS (SELECT 1 FROM friend_mutes m WHERE m.user_id = f.id AND m.friend_id = $1)`, [userId]);
  if (!rows.length) return;
  const message = `${await displayName(db, userId)} desbloqueou ${amount} ${amount === 1 ? 'conquista' : 'conquistas'} em ${title}.`;
  for (const { id } of rows) await notify(db, id, 'FRIEND_UNLOCK', message, `unlock:${userId}:${dayOf(new Date())}:${title}`);
}

/** Guarda quanto a pessoa tem hoje em uma loja, para o gráfico de evolução. */
export async function snapshot(db, userId, store) {
  const { rows } = await db.query(
    `SELECT c.score, (SELECT coalesce(sum(unlocked), 0) FROM games g WHERE g.user_id = c.user_id AND g.store = c.store)::int AS achievements
     FROM connections c WHERE c.user_id = $1 AND c.store = $2`, [userId, store]);
  if (!rows.length) return;
  const score = rows[0].score ? JSON.parse(rows[0].score) : null;
  const [unit, value] = store === 'XBOX' && score?.gamerscore != null ? ['Gamerscore', score.gamerscore]
    : store === 'RETROARCH' && score?.points != null ? ['pontos', score.points]
      : [store === 'PLAYSTATION' ? 'troféus' : 'conquistas', rows[0].achievements];
  await db.query(
    `INSERT INTO score_history (user_id, store, day, unit, value) VALUES ($1, $2, $3, $4, $5)
     ON CONFLICT (user_id, store, day) DO UPDATE SET unit = $4, value = $5`,
    [userId, store, dayOf(new Date()), unit, value]);
}

/** Compara o que havia com o que a loja mandou agora. A primeira importação não conta como novidade. */
export async function recordSync(db, userId, store, before, games) {
  if (!before.length) return;
  const key = (externalId, title) => externalId || title;
  const previous = new Map(before.map((row) => [key(row.external_id, row.title), row]));
  for (const game of games) {
    const old = previous.get(key(game.externalId, game.title));
    const amount = game.unlocked - (old?.unlocked ?? 0);
    if (amount <= 0) continue;
    await addEvent(db, userId, 'UNLOCKED', { store, title: game.title, amount });
    await tellFriends(db, userId, game.title, amount);
    const complete = game.total > 0 && game.unlocked >= game.total;
    if (complete && !(old && old.total > 0 && old.unlocked >= old.total)) {
      await addEvent(db, userId, 'COMPLETED', { store, title: game.title });
    }
  }
}

export async function xpOf(db, userId) {
  const { rows } = await db.query(
    `SELECT
       (SELECT coalesce(sum(unlocked), 0) FROM games WHERE user_id = $1 AND NOT manual)::int AS achievements,
       (SELECT count(*) FROM games WHERE user_id = $1 AND NOT manual AND total > 0 AND unlocked >= total)::int AS completed,
       (SELECT count(*) FROM games WHERE user_id = $1 AND NOT manual AND platinum)::int AS platinums,
       (SELECT count(DISTINCT day) FROM play_days WHERE user_id = $1)::int AS days,
       (SELECT coalesce(sum(xp), 0) FROM quest_log WHERE user_id = $1)::int AS quests,
       (SELECT count(*) FROM goals WHERE user_id = $1 AND completed_at IS NOT NULL)::int AS goals`,
    [userId]);
  const row = rows[0];
  return row.achievements * XP.achievement + row.completed * XP.completed + row.platinums * XP.platinum
    + row.days * XP.playDay + row.quests + row.goals * XP.goal;
}

async function goalsOf(db, userId) {
  const { rows } = await db.query(
    `SELECT o.id, o.store, o.title, to_char(o.deadline, 'YYYY-MM-DD') AS deadline, o.completed_at IS NOT NULL AS done,
            g.unlocked, g.total, g.image, g.manual
     FROM goals o LEFT JOIN LATERAL (
       SELECT unlocked, total, image, manual FROM games
       WHERE user_id = o.user_id AND store = o.store AND title = o.title ORDER BY unlocked DESC LIMIT 1
     ) g ON true
     WHERE o.user_id = $1 ORDER BY done, o.deadline, o.id`, [userId]);
  const today = dayOf(new Date());
  return rows.map((row) => ({
    ...row,
    unlocked: row.unlocked ?? 0,
    total: row.total ?? 0,
    image: row.image ?? '',
    manual: row.manual ?? false,
    daysLeft: daysBetween(today, row.deadline),
  }));
}

/** Fecha metas e missões cumpridas, gera lembretes e avisa quando o nível sobe. */
export async function refreshProgress(db, userId, { opened = false } = {}) {
  const today = dayOf(new Date());

  for (const goal of await goalsOf(db, userId)) {
    if (goal.done) continue;
    if (goal.total > 0 && goal.unlocked >= goal.total) {
      // Meta de jogo preenchido à mão fecha, mas é apagada para não render XP.
      await db.query(goal.manual ? 'DELETE FROM goals WHERE id = $1' : 'UPDATE goals SET completed_at = now() WHERE id = $1', [goal.id]);
      await notify(db, userId, 'GOAL', `Meta cumprida: você completou ${goal.title}!`, `goal-done:${goal.id}`);
    } else if (goal.daysLeft >= 0 && goal.daysLeft <= DUE_DAYS) {
      const when = goal.daysLeft === 0 ? 'vence hoje' : goal.daysLeft === 1 ? 'vence amanhã' : `vence em ${goal.daysLeft} dias`;
      await notify(db, userId, 'REMINDER', `Sua meta de ${goal.title} ${when}.`, `goal-due:${goal.id}:${goal.deadline}`);
    }
  }

  const { rows: last } = await db.query("SELECT to_char(max(day), 'YYYY-MM-DD') AS day FROM play_days WHERE user_id = $1", [userId]);
  if (last[0].day && daysBetween(last[0].day, today) >= INACTIVE_DAYS) {
    await notify(db, userId, 'REMINDER', `Faz ${daysBetween(last[0].day, today)} dias que você não joga. Que tal uma partida?`, `inactive:${last[0].day}`);
  }

  const { rows: done } = await db.query(
    `SELECT
       EXISTS (SELECT 1 FROM play_days WHERE user_id = $1 AND day = $2) AS play,
       EXISTS (SELECT 1 FROM events WHERE user_id = $1 AND day = $2 AND type = 'UNLOCKED') AS unlock`,
    [userId, today]);
  const completed = { OPEN: opened, PLAY: done[0].play, UNLOCK: done[0].unlock };
  for (const quest of QUESTS.filter((item) => completed[item.id])) {
    await db.query('INSERT INTO quest_log (user_id, day, quest, xp) VALUES ($1, $2, $3, $4) ON CONFLICT DO NOTHING',
      [userId, today, quest.id, quest.xp]);
  }

  const current = levelOf(await xpOf(db, userId));
  const { rows: seen } = await db.query('SELECT level_seen FROM users WHERE id = $1', [userId]);
  const before = seen[0].level_seen;
  if (current.level > before) {
    // O UPDATE condicionado evita avisar duas vezes quando duas telas carregam juntas.
    const { rows } = await db.query('UPDATE users SET level_seen = $2 WHERE id = $1 AND level_seen = $3 RETURNING 1',
      [userId, current.level, before]);
    if (rows.length && before > 0) {
      await notify(db, userId, 'LEVEL', `Você subiu para o nível ${current.level} (${current.title}).`, `level:${current.level}`);
      await addEvent(db, userId, 'LEVEL_UP', { title: current.title, amount: current.level });
    }
  }
  return current;
}

/** Dias seguidos com a missão de abrir o app, contando até hoje. */
async function streakOf(db, userId) {
  const { rows } = await db.query(
    "SELECT to_char(day, 'YYYY-MM-DD') AS day FROM quest_log WHERE user_id = $1 AND quest = 'OPEN' ORDER BY day DESC", [userId]);
  let expected = dayOf(new Date());
  let streak = 0;
  for (const { day } of rows) {
    if (day !== expected) break;
    streak += 1;
    expected = addDays(expected, -1);
  }
  return streak;
}

function longestRun(days) {
  let best = 0;
  let run = 0;
  let previous;
  for (const day of days) {
    run = previous && daysBetween(previous, day) === 1 ? run + 1 : 1;
    best = Math.max(best, run);
    previous = day;
  }
  return best;
}

const idParam = { type: 'object', properties: { id: { type: 'integer', minimum: 1, maximum: 2147483647 } } };

export function progressRoutes(app, { db }) {
  app.get('/progress', async ({ account }) => {
    const level = await refreshProgress(db, account.id, { opened: true });
    const { rows } = await db.query('SELECT quest FROM quest_log WHERE user_id = $1 AND day = $2', [account.id, dayOf(new Date())]);
    const { rows: unread } = await db.query('SELECT count(*)::int AS total FROM notifications WHERE user_id = $1 AND NOT read', [account.id]);
    return {
      ...level,
      streak: await streakOf(db, account.id),
      unread: unread[0].total,
      quests: QUESTS.map((quest) => ({ ...quest, done: rows.some((row) => row.quest === quest.id) })),
    };
  });

  app.get('/goals', async ({ account }) => {
    await refreshProgress(db, account.id);
    return goalsOf(db, account.id);
  });

  app.post('/goals', {
    schema: {
      body: {
        type: 'object',
        required: ['gameId', 'days'],
        properties: { gameId: { type: 'integer', minimum: 1, maximum: 2147483647 }, days: { type: 'integer', minimum: 1, maximum: 365 } },
      },
    },
  }, async ({ account, body }, reply) => {
    const deadline = addDays(dayOf(new Date()), body.days);
    const { rows } = await db.query('SELECT store, title, unlocked, total FROM games WHERE id = $1 AND user_id = $2', [body.gameId, account.id]);
    const game = rows[0];
    if (!game) return reply.code(404).send({ error: 'Jogo não encontrado. Atualize a biblioteca.' });
    if (game.total <= 0) return reply.code(400).send({ error: 'Esse jogo não informa o total de conquistas.' });
    if (game.unlocked >= game.total) return reply.code(400).send({ error: 'Você já completou esse jogo.' });
    const open = (await goalsOf(db, account.id)).filter((goal) => !goal.done);
    if (open.length >= GOAL_LIMIT && !open.some((goal) => goal.store === game.store && goal.title === game.title)) {
      return reply.code(400).send({ error: `O limite é de ${GOAL_LIMIT} metas abertas.` });
    }
    await db.query(
      `INSERT INTO goals (user_id, store, title, deadline) VALUES ($1, $2, $3, $4)
       ON CONFLICT (user_id, store, title) DO UPDATE SET deadline = $4`,
      [account.id, game.store, game.title, deadline]);
    return reply.code(201).send(await goalsOf(db, account.id));
  });

  // Meta cumprida fica guardada: é parte do histórico e do XP.
  app.delete('/goals/:id', { schema: { params: idParam } }, async ({ account, params }, reply) => {
    await db.query('DELETE FROM goals WHERE id = $1 AND user_id = $2 AND completed_at IS NULL', [params.id, account.id]);
    return reply.code(204).send();
  });

  app.get('/notifications', async ({ account }) => {
    await refreshProgress(db, account.id);
    const { rows } = await db.query(
      `SELECT id, type, message, read, to_char(created_at AT TIME ZONE 'America/Sao_Paulo', 'YYYY-MM-DD"T"HH24:MI') AS "createdAt"
       FROM notifications WHERE user_id = $1 ORDER BY id DESC LIMIT 200`, [account.id]);
    return rows;
  });

  app.post('/notifications/read', async ({ account }, reply) => {
    await db.query('UPDATE notifications SET read = true WHERE user_id = $1', [account.id]);
    return reply.code(204).send();
  });

  // Quem aparece no mural: a própria pessoa e os amigos aceitos.
  const CIRCLE = `(SELECT $1::int UNION
    SELECT CASE WHEN requester_id = $1 THEN addressee_id ELSE requester_id END
    FROM friendships WHERE accepted AND (requester_id = $1 OR addressee_id = $1))`;

  app.get('/feed', async ({ account }) => {
    const { rows: events } = await db.query(
      `SELECT e.id, e.type, e.store, e.title, e.amount, to_char(e.day, 'YYYY-MM-DD') AS day,
              u.id AS user_id, u.name, u.nickname, u.avatar, u.photo
       FROM events e JOIN users u ON u.id = e.user_id
       WHERE e.user_id IN ${CIRCLE} ORDER BY e.id DESC LIMIT 60`, [account.id]);
    const { rows: reactions } = await db.query(
      'SELECT event_id, user_id, reaction FROM reactions WHERE event_id = ANY($1::int[])', [events.map((item) => item.id)]);
    return events.map(({ user_id: userId, name, nickname, avatar, photo, ...event }) => {
      const own = reactions.filter((item) => item.event_id === event.id);
      return {
        ...event,
        person: { id: userId, name: nickname || name, avatar, photo: avatar === 'photo' ? photo : '' },
        me: userId === account.id,
        reactions: REACTIONS.map((reaction) => ({ reaction, count: own.filter((item) => item.reaction === reaction).length })),
        mine: own.find((item) => item.user_id === account.id)?.reaction ?? null,
      };
    });
  });

  // Reação vazia tira a que havia.
  app.put('/feed/:id/reaction', {
    config: { rateLimit: { max: 60, timeWindow: '1 minute' } },
    schema: { params: idParam, body: { type: 'object', required: ['reaction'], properties: { reaction: { type: 'string', enum: ['', ...REACTIONS] } } } },
  }, async ({ account, params, body }, reply) => {
    const { rows } = await db.query(`SELECT user_id, title FROM events WHERE id = $2 AND user_id IN ${CIRCLE}`, [account.id, params.id]);
    if (!rows.length || rows[0].user_id === account.id) return reply.code(404).send({ error: 'Não dá para reagir a essa publicação.' });
    if (!body.reaction) {
      await db.query('DELETE FROM reactions WHERE event_id = $1 AND user_id = $2', [params.id, account.id]);
    } else {
      await db.query(
        'INSERT INTO reactions (event_id, user_id, reaction) VALUES ($1, $2, $3) ON CONFLICT (event_id, user_id) DO UPDATE SET reaction = $3',
        [params.id, account.id, body.reaction]);
      await notify(db, rows[0].user_id, 'REACTION', `${await displayName(db, account.id)} reagiu à sua novidade no mural.`,
        `reaction:${params.id}:${account.id}`);
    }
    return reply.code(204).send();
  });

  // period: "AAAA-MM" (mês) ou "AAAA" (ano).
  app.get('/recap', {
    schema: { querystring: { type: 'object', required: ['period'], properties: { period: { type: 'string', pattern: '^\\d{4}(-(0[1-9]|1[0-2]))?$' } } } },
  }, async ({ account, query }) => {
    const params = [account.id, `${query.period}%`];
    const { rows: plays } = await db.query(
      "SELECT to_char(day, 'YYYY-MM-DD') AS day, title FROM play_days WHERE user_id = $1 AND day::text LIKE $2 ORDER BY day", params);
    const { rows: totals } = await db.query(
      `SELECT coalesce(sum(amount) FILTER (WHERE type = 'UNLOCKED'), 0)::int AS achievements,
              (count(*) FILTER (WHERE type = 'COMPLETED'))::int AS completed
       FROM events WHERE user_id = $1 AND day::text LIKE $2`, params);
    const perGame = new Map();
    for (const { title } of plays) perGame.set(title, (perGame.get(title) ?? 0) + 1);
    const top = [...perGame].sort((a, b) => b[1] - a[1] || a[0].localeCompare(b[0], 'pt-BR'))[0];
    const days = [...new Set(plays.map((item) => item.day))];
    // O que a pessoa jogou no período, com a nota e o comentário do diário (de qualquer data).
    const { rows: notes } = await db.query('SELECT game_key, stars, comment FROM reviews WHERE user_id = $1', [account.id]);
    const played = [...perGame]
      .sort((a, b) => b[1] - a[1] || a[0].localeCompare(b[0], 'pt-BR'))
      .slice(0, 50)
      .map(([title, count]) => {
        const note = notes.find((item) => item.game_key === titleKey(title));
        return { title, days: count, stars: note?.stars ?? null, comment: note?.comment ?? '' };
      });
    const rated = played.filter((item) => item.stars != null);
    return {
      played,
      averageStars: rated.length ? Math.round((rated.reduce((sum, item) => sum + item.stars, 0) / rated.length) * 10) / 10 : null,
      period: query.period,
      days: days.length,
      streak: longestRun(days),
      games: perGame.size,
      achievements: totals[0].achievements,
      completed: totals[0].completed,
      topGame: top?.[0] ?? '',
      topGameDays: top?.[1] ?? 0,
    };
  });

  // Evolução de cada loja desde a primeira sincronização registrada.
  app.get('/evolution', async ({ account }) => {
    const { rows: stores } = await db.query('SELECT store FROM connections WHERE user_id = $1', [account.id]);
    for (const { store } of stores) await snapshot(db, account.id, store);
    const { rows } = await db.query(
      "SELECT store, unit, value, to_char(day, 'YYYY-MM-DD') AS day FROM score_history WHERE user_id = $1 ORDER BY day", [account.id]);
    return STORES.flatMap((store) => {
      const own = rows.filter((row) => row.store === store);
      if (!own.length) return [];
      // Se a unidade mudou no caminho, vale a mais recente: não dá para misturar na mesma linha.
      const { unit } = own.at(-1);
      return [{ store, unit, points: own.filter((row) => row.unit === unit).slice(-180).map(({ day, value }) => ({ day, value })) }];
    });
  });

  app.put('/friends/:id/notify', {
    schema: { params: idParam, body: { type: 'object', required: ['on'], properties: { on: { type: 'boolean' } } } },
  }, async ({ account, params, body }, reply) => {
    const { rows } = await db.query(`SELECT 1 FROM (${FRIENDS}) f WHERE f.id = $2`, [account.id, params.id]);
    if (!rows.length) return reply.code(404).send({ error: 'Vocês não são amigos.' });
    await db.query(body.on ? 'DELETE FROM friend_mutes WHERE user_id = $1 AND friend_id = $2'
      : 'INSERT INTO friend_mutes (user_id, friend_id) VALUES ($1, $2) ON CONFLICT DO NOTHING', [account.id, params.id]);
    return reply.code(204).send();
  });

  // "O que jogar agora?": começados e mais perto de 100%.
  app.get('/suggestions', async ({ account }) => {
    const { rows } = await db.query(
      `SELECT g.id, g.store, g.title, g.unlocked, g.total, g.image, g.last_played, m.status AS mark
       FROM games g LEFT JOIN game_marks m ON m.user_id = g.user_id AND m.store = g.store AND m.title = g.title
       WHERE g.user_id = $1 AND g.total > 0 AND g.unlocked > 0 AND g.unlocked < g.total`, [account.id]);
    return rows
      .filter((row) => gameStatus(row) !== 'NEVER')
      .sort((a, b) => b.unlocked / b.total - a.unlocked / a.total || (a.total - a.unlocked) - (b.total - b.unlocked))
      .slice(0, 10)
      .map(({ id, store, title, unlocked, total, image }) => ({ id, store, title, unlocked, total, image }));
  });
}
