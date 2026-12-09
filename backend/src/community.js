// Calendário de jogo, amigos e ranking. Registrado dentro das rotas com login (request.account).
import { randomInt } from 'node:crypto';
import { gameStatus } from './games.js';
import { displayName, levelOf, notify, xpOf } from './progress.js';

const TIME_ZONE = 'America/Sao_Paulo';
const dayFormat = new Intl.DateTimeFormat('en-CA', { timeZone: TIME_ZONE, year: 'numeric', month: '2-digit', day: '2-digit' });

/** Dia no horário de Brasília, "AAAA-MM-DD". */
export const dayOf = (date) => dayFormat.format(new Date(date));

export async function recordPlay(db, userId, store, title, date) {
  if (!date) return;
  await db.query('INSERT INTO play_days (user_id, day, store, title) VALUES ($1, $2, $3, $4) ON CONFLICT DO NOTHING',
    [userId, dayOf(date), store, String(title).slice(0, 120)]);
}

const LIMIT = 50;
// Sem 0/O e 1/I, para ditar o código sem confusão.
const ALPHABET = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789';
const newCode = () => Array.from({ length: 8 }, () => ALPHABET[randomInt(ALPHABET.length)]).join('');
const idParam = { type: 'object', properties: { id: { type: 'integer', minimum: 1 } } };

export function communityRoutes(app, { db }) {
  const limited = { rateLimit: { max: 20, timeWindow: '1 minute' } };

  app.get('/calendar', {
    schema: { querystring: { type: 'object', required: ['month'], properties: { month: { type: 'string', pattern: '^\\d{4}-(0[1-9]|1[0-2])$' } } } },
  }, async ({ account, query }) => {
    const { rows } = await db.query(
      `SELECT to_char(day, 'YYYY-MM-DD') AS day, store, title FROM play_days
       WHERE user_id = $1 AND to_char(day, 'YYYY-MM') = $2 ORDER BY day, store, title`,
      [account.id, query.month],
    );
    const days = new Map();
    for (const { day, store, title } of rows) {
      if (!days.has(day)) days.set(day, { day, games: [] });
      days.get(day).games.push({ store, title });
    }
    return [...days.values()];
  });

  app.post('/games/:id/played', { schema: { params: idParam } }, async ({ account, params }, reply) => {
    const { rows } = await db.query('SELECT store, title FROM games WHERE id = $1 AND user_id = $2', [params.id, account.id]);
    if (!rows.length) return reply.code(404).send({ error: 'Jogo não encontrado.' });
    await recordPlay(db, account.id, rows[0].store, rows[0].title, new Date());
    return reply.code(204).send();
  });

  async function friendCode(userId) {
    for (let attempt = 0; attempt < 5; attempt += 1) {
      const { rows } = await db.query('SELECT friend_code FROM users WHERE id = $1', [userId]);
      if (rows[0].friend_code) return rows[0].friend_code;
      const code = newCode();
      await db.query(
        `UPDATE users SET friend_code = $2 WHERE id = $1 AND friend_code IS NULL
         AND NOT EXISTS (SELECT 1 FROM users WHERE friend_code = $2)`, [userId, code]);
    }
    throw new Error('não foi possível gerar o código');
  }

  const friendIds = async (userId) => (await db.query(
    `SELECT CASE WHEN requester_id = $1 THEN addressee_id ELSE requester_id END AS id
     FROM friendships WHERE accepted AND (requester_id = $1 OR addressee_id = $1)`, [userId])).rows.map((row) => row.id);

  // O que um amigo enxerga: apelido (ou nome), imagem e jogos. Nunca o e-mail.
  async function person(userId) {
    const { rows } = await db.query('SELECT id, name, nickname, avatar, photo FROM users WHERE id = $1', [userId]);
    const { id, name, nickname, avatar, photo } = rows[0];
    return { id, name: nickname || name, avatar, photo: avatar === 'photo' ? photo : '', level: levelOf(await xpOf(db, id)).level };
  }

  async function gamesOf(userId) {
    const { rows } = await db.query(
      `SELECT g.store, g.title, g.unlocked, g.total, g.platinum, g.image, g.last_played, m.status AS mark
       FROM games g LEFT JOIN game_marks m ON m.user_id = g.user_id AND m.store = g.store AND m.title = g.title
       WHERE g.user_id = $1 ORDER BY g.last_played DESC NULLS LAST, g.unlocked DESC, g.title`, [userId]);
    return rows.map(({ last_played: lastPlayed, mark, ...row }) => ({ ...row, status: gameStatus({ ...row, last_played: lastPlayed, mark }) }));
  }

  const nowPlaying = (games) => {
    const current = games.find((item) => item.status === 'PLAYING');
    return current ? { title: current.title, store: current.store } : null;
  };

  app.get('/friends', async ({ account }) => {
    const friends = [];
    for (const id of await friendIds(account.id)) friends.push({ ...(await person(id)), playing: nowPlaying(await gamesOf(id)) });
    const { rows } = await db.query('SELECT requester_id AS id FROM friendships WHERE addressee_id = $1 AND NOT accepted', [account.id]);
    const requests = [];
    for (const { id } of rows) requests.push(await person(id));
    return { code: await friendCode(account.id), friends: friends.sort((a, b) => a.name.localeCompare(b.name, 'pt-BR')), requests };
  });

  app.post('/friends', {
    config: limited,
    schema: { body: { type: 'object', required: ['code'], properties: { code: { type: 'string', maxLength: 20 } } } },
  }, async ({ account, body }, reply) => {
    const { rows } = await db.query('SELECT id FROM users WHERE friend_code = $1', [body.code.trim().toUpperCase()]);
    const other = rows[0]?.id;
    if (!other) return reply.code(404).send({ error: 'Código não encontrado.' });
    if (other === account.id) return reply.code(400).send({ error: 'Esse é o seu próprio código.' });
    if ((await friendIds(account.id)).length >= LIMIT) return reply.code(400).send({ error: `O limite é de ${LIMIT} amigos.` });
    // Se a outra pessoa já tinha convidado, o convite vale como aceite.
    const accepted = await db.query('UPDATE friendships SET accepted = true WHERE requester_id = $1 AND addressee_id = $2 RETURNING 1', [other, account.id]);
    if (!accepted.rows.length) {
      await db.query('INSERT INTO friendships (requester_id, addressee_id) VALUES ($1, $2) ON CONFLICT DO NOTHING', [account.id, other]);
    }
    const sender = await displayName(db, account.id);
    if (accepted.rows.length) await notify(db, other, 'FRIEND', `${sender} aceitou seu convite.`, `accepted:${account.id}:${dayOf(new Date())}`);
    else await notify(db, other, 'FRIEND', `${sender} quer ser seu amigo.`, `invite:${account.id}:${dayOf(new Date())}`);
    return reply.code(201).send({ accepted: accepted.rows.length > 0 });
  });

  app.post('/friends/:id/accept', { schema: { params: idParam } }, async ({ account, params }, reply) => {
    const { rows } = await db.query('UPDATE friendships SET accepted = true WHERE requester_id = $1 AND addressee_id = $2 RETURNING 1', [params.id, account.id]);
    if (!rows.length) return reply.code(404).send({ error: 'Convite não encontrado.' });
    await notify(db, params.id, 'FRIEND', `${await displayName(db, account.id)} aceitou seu convite.`, `accepted:${account.id}:${dayOf(new Date())}`);
    return reply.code(204).send();
  });

  // Recusa um convite ou desfaz a amizade.
  app.delete('/friends/:id', { schema: { params: idParam } }, async ({ account, params }, reply) => {
    await db.query('DELETE FROM friendships WHERE (requester_id = $1 AND addressee_id = $2) OR (requester_id = $2 AND addressee_id = $1)',
      [account.id, params.id]);
    return reply.code(204).send();
  });

  async function stats(userId, games) {
    const month = dayOf(new Date()).slice(0, 7);
    const { rows: days } = await db.query(
      `SELECT count(DISTINCT day)::int AS days FROM play_days WHERE user_id = $1 AND to_char(day, 'YYYY-MM') = $2`, [userId, month]);
    const { rows: time } = await db.query('SELECT sum(play_minutes)::int AS minutes FROM connections WHERE user_id = $1', [userId]);
    const of = (store) => games.filter((item) => item.store === store).reduce((sum, item) => sum + item.unlocked, 0);
    return {
      achievements: games.reduce((sum, item) => sum + item.unlocked, 0),
      games: games.length,
      completed: games.filter((item) => item.status === 'COMPLETE').length,
      platinums: games.filter((item) => item.platinum).length,
      xbox: of('XBOX'),
      playstation: of('PLAYSTATION'),
      nintendo: of('NINTENDO'),
      retroarch: of('RETROARCH'),
      steam: of('STEAM'),
      daysThisMonth: days[0].days,
      // Só a PlayStation informa tempo de jogo; null = não se sabe.
      playMinutes: time[0].minutes,
    };
  }

  app.get('/friends/:id', { schema: { params: idParam } }, async ({ account, params }, reply) => {
    if (!(await friendIds(account.id)).includes(params.id)) return reply.code(404).send({ error: 'Vocês não são amigos.' });
    const games = await gamesOf(params.id);
    const { rows: muted } = await db.query('SELECT 1 FROM friend_mutes WHERE user_id = $1 AND friend_id = $2', [account.id, params.id]);
    return {
      notify: muted.length === 0,
      person: { ...(await person(params.id)), playing: nowPlaying(games) },
      stats: await stats(params.id, games),
      games: games.slice(0, 100).map(({ store, title, unlocked, total, image, status }) => ({ store, title, unlocked, total, image, status })),
    };
  });

  app.get('/ranking', async ({ account }) => {
    const entries = [];
    for (const id of [account.id, ...(await friendIds(account.id))]) {
      entries.push({ ...(await person(id)), me: id === account.id, ...(await stats(id, await gamesOf(id))) });
    }
    return entries;
  });
}
