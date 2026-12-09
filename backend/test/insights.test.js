import assert from 'node:assert/strict';
import { randomBytes } from 'node:crypto';
import { after, before, test } from 'node:test';
import { buildApp } from '../src/app.js';
import { seedFlags } from '../src/admin.js';
import { openDb } from '../src/db.js';
import { durationText } from '../src/insights.js';

const ADMIN = 'chave-de-admin-de-teste';
let db, app, plain;

const at = (hoursAgo) => new Date(Date.now() - hoursAgo * 3_600_000).toISOString();
// A chave da loja decide o que cada pessoa tem: "tudo" = jogo completo com datas; senão, só a primeira.
const list = async ({ credential }) => credential === 'tudo'
  ? [
    { name: 'Chefão Final', unlocked: true, unlockedAt: at(30), image: '' },
    { name: 'Em Dupla', unlocked: true, unlockedAt: at(20), image: '' },
    { name: 'Último Capítulo', unlocked: true, unlockedAt: at(10), image: '' },
  ]
  : [
    { name: 'Chefão Final', unlocked: false, image: '' },
    { name: 'Em Dupla', unlocked: credential === 'dupla-feita', image: '' },
    { name: 'Último Capítulo', unlocked: true, image: '' },
  ];
const games = async ({ credential }) => [
  { title: 'Aventura Épica', unlocked: credential === 'tudo' ? 3 : 1, total: 3, platinum: credential === 'tudo', externalId: 'a1', image: '' },
  { title: 'Jogo Curto', unlocked: 2, total: 10, platinum: false, externalId: 'c1', image: '' },
];

before(async () => {
  db = await openDb({ url: process.env.TEST_DATABASE_URL });
  const build = (adminToken) => buildApp({
    db, adminToken,
    mailer: { sendReset: async () => {} },
    jwtSecret: randomBytes(32).toString('hex'),
    tokenKey: randomBytes(32).toString('hex'),
    authLimit: 1000,
    providers: { XBOX: games, achievements: { XBOX: list } },
  });
  app = await build(ADMIN);
  plain = await build('');
});
after(async () => {
  await app.close();
  await plain.close();
  await db.close();
});

const call = async (method, url, payload, token, headers = {}) => {
  const response = await app.inject({ method, url, payload, headers: { ...(token ? { authorization: `Bearer ${token}` } : {}), ...headers } });
  return { status: response.statusCode, body: response.body ? response.json() : null };
};
const admin = (method, url, payload) => call(method, url, payload, null, { 'x-admin-token': ADMIN });

let counter = 0;
async function newUser(name, credential = 'chave') {
  const email = `insights${Date.now()}${counter++}@exemplo.com`;
  const token = (await call('POST', '/auth/register', { name, email, password: 'senha-de-teste' })).body.token;
  await call('POST', '/connections/XBOX', { credential }, token);
  const library = (await call('GET', '/library', undefined, token)).body;
  const id = (title) => library.find((game) => game.title === title).copies[0].id;
  return { token, id, userId: (await db.query('SELECT id FROM users WHERE email = $1', [email])).rows[0].id };
}
const befriend = async (a, b) => {
  const code = (await call('GET', '/friends', undefined, b.token)).body.code;
  await call('POST', '/friends', { code }, a.token);
  await call('POST', `/friends/${a.userId}/accept`, undefined, b.token);
};
const notices = async (user) => (await call('GET', '/notifications', undefined, user.token)).body;

test('duração aparece em horas e depois em dias', () => {
  assert.equal(durationText(20), 'menos de 1 h');
  assert.equal(durationText(12 * 60), 'cerca de 12 h');
  assert.equal(durationText(5 * 24 * 60), 'cerca de 5 dias');
});

test('o admin só existe com chave e só abre para quem a tem', async () => {
  assert.equal((await plain.inject({ method: 'GET', url: '/admin' })).statusCode, 404);
  assert.equal((await app.inject({ method: 'GET', url: '/admin' })).statusCode, 200);
  assert.equal((await call('GET', '/admin/api/flags')).status, 401);
  assert.equal((await call('GET', '/admin/api/flags', undefined, null, { 'x-admin-token': 'errada' })).status, 401);
  assert.equal((await admin('GET', '/admin/api/flags')).status, 200);
});

test('conquista perdível: só avisa do que a pessoa ainda não tem, com ponto e fonte', async () => {
  const ana = await newUser('Ana');
  assert.deepEqual((await call('GET', `/games/${ana.id('Aventura Épica')}/achievements`, undefined, ana.token)).body.alerts, []);

  const created = await admin('POST', '/admin/api/flags', {
    game: 'aventura epica', kind: 'MISSABLE', achievement: 'Chefão Final', note: 'Antes do capítulo 5', source: 'Guia da Wiki',
  });
  assert.equal(created.status, 201);
  await admin('POST', '/admin/api/flags', { game: 'Aventura Épica', kind: 'MISSABLE', achievement: 'Último Capítulo', note: 'Depois do fim', source: 'Guia' });

  const opened = (await call('GET', `/games/${ana.id('Aventura Épica')}/achievements`, undefined, ana.token)).body;
  // "Último Capítulo" ela já tem: não vale avisar.
  assert.deepEqual(opened.alerts, [{ achievement: 'Chefão Final', note: 'Antes do capítulo 5', source: 'Guia da Wiki' }]);
  assert.equal(opened.items.find((item) => item.name === 'Chefão Final').missable, true);
  assert.equal(opened.items.find((item) => item.name === 'Em Dupla').missable, false);
});

test('sugestão da comunidade só aparece depois da revisão', async () => {
  const bia = await newUser('Bia');
  const game = bia.id('Jogo Curto');
  const body = { gameId: game, kind: 'MISSABLE', achievement: 'Colecionador', note: 'Fase 3', source: 'Fórum' };
  assert.equal((await call('POST', '/flags/suggest', { ...body, note: '' }, bia.token)).status, 400);
  assert.equal((await call('POST', '/flags/suggest', { ...body, source: '  ' }, bia.token)).status, 400);
  assert.equal((await call('POST', '/flags/suggest', { ...body, gameId: 999999 }, bia.token)).status, 404);
  assert.equal((await call('POST', '/flags/suggest', body, bia.token)).status, 201);
  assert.equal((await call('POST', '/flags/suggest', body, bia.token)).status, 409);

  assert.deepEqual((await call('GET', `/games/${game}/achievements`, undefined, bia.token)).body.alerts, []);
  const pending = (await admin('GET', '/admin/api/flags?status=PENDING')).body.find((item) => item.achievement === 'Colecionador');
  assert.equal(pending.source, 'Fórum');
  assert.equal((await admin('PATCH', `/admin/api/flags/${pending.id}`, { status: 'PUBLISHED' })).status, 200);
  const published = (await admin('GET', '/admin/api/flags?status=PUBLISHED')).body;
  assert.ok(published.some((item) => item.achievement === 'Colecionador'));
  assert.equal((await admin('DELETE', `/admin/api/flags/${pending.id}`)).status, 204);
});

test('estimativa: poucos dados não chutam; com amostra suficiente mostra a mediana e a base', async () => {
  const eva = await newUser('Eva');
  const game = eva.id('Aventura Épica');
  assert.equal((await call('GET', `/games/${game}/insights`, undefined, eva.token)).body.estimate, null);

  // 5 jogadores completaram em 2, 4, 6, 8 e 10 horas: a mediana é 6 h.
  for (const [index, hours] of [2, 4, 6, 8, 10].entries()) {
    const other = await newUser(`Jogador${index}`);
    await db.query('INSERT INTO completion_times (user_id, game_key, minutes) VALUES ($1, $2, $3)', [other.userId, 'aventura epica', hours * 60]);
  }
  const { estimate } = (await call('GET', `/games/${game}/insights`, undefined, eva.token)).body;
  assert.equal(estimate.minutes, 360);
  assert.equal(estimate.sample, 5);
  assert.equal(estimate.text, 'cerca de 6 h');
  assert.equal(estimate.basis, 'baseado em 5 jogadores');
});

test('platinas rápidas: só jogos com estimativa, do mais curto ao mais longo, com o XP', async () => {
  const gil = await newUser('Gil');
  // Aventura Épica tem 1 de 3; Jogo Curto não tem amostra e fica de fora.
  const all = (await call('GET', '/quick', undefined, gil.token)).body;
  assert.deepEqual(all.items.map((item) => item.title), ['Aventura Épica']);
  assert.equal(all.items[0].estimate.minutes, 360);
  assert.equal(all.items[0].xp, 2 * 10 + 200);
  assert.ok(all.xpToNext > 0);
  assert.equal((await call('GET', '/quick?hours=5', undefined, gil.token)).body.items.length, 0);
  assert.equal((await call('GET', '/quick?hours=6', undefined, gil.token)).body.items.length, 1);
});

test('abrir um jogo completo guarda o tempo entre a primeira e a última conquista', async () => {
  const ivo = await newUser('Ivo', 'tudo');
  await call('GET', `/games/${ivo.id('Aventura Épica')}/achievements`, undefined, ivo.token);
  const { rows } = await db.query('SELECT minutes FROM completion_times WHERE user_id = $1', [ivo.userId]);
  assert.equal(rows[0].minutes, 20 * 60);
});

test('parceiro: lista só amigos sem a conquista e respeita quem silenciou', async () => {
  await admin('POST', '/admin/api/flags', { game: 'Aventura Épica', kind: 'MULTIPLAYER', achievement: 'Em Dupla', note: 'Exige 2 jogadores', source: 'Guia' });
  const ana = await newUser('Ana Parceira');
  const [bia, caio, dora] = [await newUser('Bia P'), await newUser('Caio P', 'dupla-feita'), await newUser('Dora P')];
  for (const friend of [bia, caio, dora]) await befriend(ana, friend);
  await call('PUT', `/friends/${ana.userId}/notify`, { on: false }, dora.token);

  const game = ana.id('Aventura Épica');
  const found = (await call('GET', `/games/${game}/partners?achievement=Em%20Dupla`, undefined, ana.token)).body;
  // Caio já tem a conquista; Bia e Dora ainda não.
  assert.deepEqual(found.friends.map((friend) => friend.name).sort(), ['Bia P', 'Dora P']);
  assert.equal((await call('GET', `/games/${game}/partners?achievement=Chef%C3%A3o%20Final`, undefined, ana.token)).status, 404);

  for (const friend of [bia, dora]) {
    assert.equal((await call('POST', `/games/${game}/partners/invite`, { friendId: friend.userId, achievement: 'Em Dupla' }, ana.token)).status, 204);
  }
  assert.ok((await notices(bia)).some((item) => item.type === 'PARTNER' && item.message.includes('Em Dupla')));
  assert.ok(!(await notices(dora)).some((item) => item.type === 'PARTNER'));
  assert.equal((await call('POST', `/games/${game}/partners/invite`, { friendId: ana.userId, achievement: 'Em Dupla' }, ana.token)).status, 404);
});

test('diário: nota e comentário por jogo, privados, e entram na retrospectiva', async () => {
  const leo = await newUser('Leo');
  const game = leo.id('Aventura Épica');
  assert.equal((await call('PUT', `/games/${game}/review`, { stars: 6 }, leo.token)).status, 400);
  assert.equal((await call('PUT', `/games/${game}/review`, { stars: 4, comment: 'x'.repeat(281) }, leo.token)).status, 400);
  assert.deepEqual((await call('PUT', `/games/${game}/review`, { stars: 4, comment: '  Final lindo  ' }, leo.token)).body, { stars: 4, comment: 'Final lindo' });
  await call('PUT', `/games/${game}/review`, { stars: 0 }, leo.token);
  assert.deepEqual((await call('GET', `/games/${game}/insights`, undefined, leo.token)).body.review, { stars: 0, comment: '' });
  await call('PUT', `/games/${game}/review`, { stars: 5, comment: 'Obra-prima' }, leo.token);

  const diary = (await call('GET', '/diary', undefined, leo.token)).body;
  assert.equal(diary.length, 1);
  assert.equal(diary[0].stars, 5);

  // Outra pessoa, mesmo amiga, não vê o diário de ninguém.
  const mia = await newUser('Mia');
  await befriend(leo, mia);
  assert.deepEqual((await call('GET', '/diary', undefined, mia.token)).body, []);
  assert.equal((await call('GET', `/games/${mia.id('Aventura Épica')}/insights`, undefined, mia.token)).body.review, null);

  await call('POST', `/games/${game}/played`, undefined, leo.token);
  const month = new Date().toISOString().slice(0, 7);
  const recap = (await call('GET', `/recap?period=${month}`, undefined, leo.token)).body;
  assert.deepEqual(recap.played, [{ title: 'Aventura Épica', days: 1, stars: 5, comment: 'Obra-prima' }]);
  assert.equal(recap.averageStars, 5);

  assert.equal((await call('DELETE', `/games/${game}/review`, undefined, leo.token)).status, 204);
  assert.deepEqual((await call('GET', '/diary', undefined, leo.token)).body, []);
});

test('o arquivo de curadoria publica as marcações com fonte', async () => {
  const { writeFile, mkdtemp } = await import('node:fs/promises');
  const { tmpdir } = await import('node:os');
  const { join } = await import('node:path');
  const file = join(await mkdtemp(join(tmpdir(), 'curadoria-')), 'curadoria.json');
  await writeFile(file, JSON.stringify([
    { game: 'Jogo do Arquivo', kind: 'MISSABLE', achievement: 'Rara', note: 'Capítulo 2', source: 'Wiki' },
    { game: 'Sem Fonte', kind: 'MISSABLE', achievement: 'X', note: 'Y' },
  ]));
  assert.equal(await seedFlags(db, new URL(`file://${file}`)), 1);
  const { rows } = await db.query("SELECT status FROM curated_flags WHERE game_title = 'Jogo do Arquivo'");
  assert.equal(rows[0].status, 'PUBLISHED');

  // Item pendente vai para revisão e não desfaz o que já foi decidido no admin.
  await writeFile(file, JSON.stringify([
    { game: 'Jogo Pendente', kind: 'MISSABLE', achievement: 'Nova', note: 'Fase 1', source: 'Wiki', status: 'PENDING' },
    { game: 'Jogo do Arquivo', kind: 'MISSABLE', achievement: 'Rara', note: 'Capítulo 2', source: 'Wiki', status: 'PENDING' },
  ]));
  await seedFlags(db, new URL(`file://${file}`));
  const after = (await db.query("SELECT game_title, status FROM curated_flags WHERE game_title IN ('Jogo Pendente', 'Jogo do Arquivo') ORDER BY game_title")).rows;
  assert.deepEqual(after, [{ game_title: 'Jogo Pendente', status: 'PENDING' }, { game_title: 'Jogo do Arquivo', status: 'PUBLISHED' }]);
});
