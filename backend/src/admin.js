// Revisão da curadoria (conquistas perdíveis e de multiplayer): página /admin protegida por ADMIN_TOKEN.
import { createHash, timingSafeEqual } from 'node:crypto';
import { readFile } from 'node:fs/promises';
import { titleKey } from './games.js';
import { KINDS } from './insights.js';

const STATUSES = ['PENDING', 'PUBLISHED', 'REJECTED'];
const idParam = { type: 'object', properties: { id: { type: 'integer', minimum: 1, maximum: 2147483647 } } };
const itemSchema = {
  type: 'object',
  required: ['game', 'kind', 'achievement', 'source'],
  properties: {
    game: { type: 'string', pattern: '\\S', maxLength: 120 },
    kind: { type: 'string', enum: KINDS },
    achievement: { type: 'string', pattern: '\\S', maxLength: 150 },
    note: { type: 'string', maxLength: 200 },
    source: { type: 'string', pattern: '\\S', maxLength: 200 },
  },
};

/**
 * Cria ou atualiza marcações já publicadas. Usada pelo admin e pelo arquivo data/curadoria.json.
 * Item com "status": "PENDING" entra só para revisão e nunca desfaz uma decisão já tomada no /admin.
 */
export async function importFlags(db, items) {
  for (const item of items) {
    if (item.status === 'PENDING') {
      await db.query(
        `INSERT INTO curated_flags (game_key, game_title, kind, achievement, achievement_key, note, source, status)
         VALUES ($1, $2, $3, $4, $5, $6, $7, 'PENDING') ON CONFLICT (game_key, kind, achievement_key) DO NOTHING`,
        [titleKey(item.game), item.game.trim(), item.kind, item.achievement.trim(), titleKey(item.achievement), (item.note ?? '').trim(), item.source.trim()]);
      continue;
    }
    await db.query(
      `INSERT INTO curated_flags (game_key, game_title, kind, achievement, achievement_key, note, source, status)
       VALUES ($1, $2, $3, $4, $5, $6, $7, 'PUBLISHED')
       ON CONFLICT (game_key, kind, achievement_key)
       DO UPDATE SET game_title = $2, achievement = $4, note = $6, source = $7, status = 'PUBLISHED'`,
      [titleKey(item.game), item.game.trim(), item.kind, item.achievement.trim(), titleKey(item.achievement), (item.note ?? '').trim(), item.source.trim()]);
  }
  return items.length;
}

/** Lê data/curadoria.json (se existir) e publica o que está nele. */
export async function seedFlags(db, file = new URL('../data/curadoria.json', import.meta.url)) {
  let items;
  try {
    items = JSON.parse(await readFile(file, 'utf8'));
  } catch (error) {
    if (error.code === 'ENOENT') return 0;
    throw error;
  }
  const valid = items.filter((item) => item?.game && KINDS.includes(item.kind) && item.achievement && item.source);
  return importFlags(db, valid);
}

const digest = (text) => createHash('sha256').update(String(text)).digest();

export async function adminRoutes(app, { db, token }) {
  // Sem ADMIN_TOKEN o admin não existe.
  if (!token) return;
  const page = await readFile(new URL('./admin.html', import.meta.url), 'utf8');

  app.get('/admin', async (request, reply) => reply
    .header('content-security-policy', "default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; connect-src 'self'; base-uri 'none'; form-action 'none'; frame-ancestors 'none'")
    .header('x-robots-tag', 'noindex')
    .type('text/html; charset=utf-8')
    .send(page));

  const guard = { rateLimit: { max: 60, timeWindow: '1 minute' } };
  const allowed = (request) => timingSafeEqual(digest(request.headers['x-admin-token'] ?? ''), digest(token));

  app.register(async (api) => {
    api.addHook('onRequest', async (request, reply) => {
      if (!allowed(request)) return reply.code(401).send({ error: 'Chave de admin inválida.' });
    });

    api.get('/admin/api/flags', {
      config: guard,
      schema: { querystring: { type: 'object', properties: { status: { type: 'string', enum: STATUSES } } } },
    }, async ({ query }) => {
      const { rows } = await db.query(
        `SELECT f.id, f.game_title AS game, f.kind, f.achievement, f.note, f.source, f.status,
                coalesce(nullif(u.nickname, ''), u.name) AS "suggestedBy"
         FROM curated_flags f LEFT JOIN users u ON u.id = f.suggested_by
         WHERE f.status = $1 ORDER BY f.game_title, f.id LIMIT 300`, [query.status ?? 'PENDING']);
      return rows;
    });

    api.post('/admin/api/flags', { config: guard, schema: { body: itemSchema } }, async ({ body }, reply) => {
      await importFlags(db, [body]);
      return reply.code(201).send({ ok: true });
    });

    api.post('/admin/api/flags/import', {
      bodyLimit: 1024 * 1024,
      config: guard,
      schema: { body: { type: 'object', required: ['items'], properties: { items: { type: 'array', maxItems: 1000, items: itemSchema } } } },
    }, async ({ body }) => ({ imported: await importFlags(db, body.items) }));

    api.patch('/admin/api/flags/:id', {
      config: guard,
      schema: {
        params: idParam,
        body: {
          type: 'object',
          properties: {
            status: { type: 'string', enum: STATUSES },
            achievement: { type: 'string', pattern: '\\S', maxLength: 150 },
            note: { type: 'string', maxLength: 200 },
            source: { type: 'string', pattern: '\\S', maxLength: 200 },
          },
        },
      },
    }, async ({ params, body }, reply) => {
      const { rows } = await db.query(
        `UPDATE curated_flags SET status = coalesce($2, status), achievement = coalesce($3, achievement),
           achievement_key = coalesce($4, achievement_key), note = coalesce($5, note), source = coalesce($6, source)
         WHERE id = $1 RETURNING id`,
        [params.id, body.status ?? null, body.achievement?.trim() ?? null, body.achievement ? titleKey(body.achievement) : null, body.note?.trim() ?? null, body.source?.trim() ?? null]);
      return rows.length ? { ok: true } : reply.code(404).send({ error: 'Marcação não encontrada.' });
    });

    api.delete('/admin/api/flags/:id', { config: guard, schema: { params: idParam } }, async ({ params }, reply) => {
      await db.query('DELETE FROM curated_flags WHERE id = $1', [params.id]);
      return reply.code(204).send();
    });
  });
}
