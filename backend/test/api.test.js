import assert from 'node:assert/strict';
import { randomBytes } from 'node:crypto';
import { after, before, test } from 'node:test';
import { buildApp } from '../src/app.js';
import { dayOf } from '../src/community.js';
import { openDb } from '../src/db.js';
import { gameStatus } from '../src/games.js';
import { createProviders, ProviderError } from '../src/providers.js';

let db, app, lastLink;

// Fontes falsas: os testes nunca chamam Xbox, PSN ou RetroAchievements de verdade.
const fake = async ({ credential }) => {
  if (credential === 'chave-ruim') throw new ProviderError('A loja recusou a chave.');
  return [{ title: 'Jogo A', unlocked: 10, total: 10, platinum: true }, { title: 'Jogo B', unlocked: 3, total: 20, platinum: false }];
};
const fakeList = async () => [{ name: 'Primeira', description: '', unlocked: true, unlockedAt: null, rarity: 50, image: '' }];
const providers = {
  XBOX: async (account) => {
    await fake(account);
    return [{ title: 'Jogo A™', unlocked: 0, total: 5, platinum: false, externalId: '9', image: 'https://exemplo.com/a.png' }];
  },
  PLAYSTATION: fake,
  RETROARCH: fake,
  achievements: { XBOX: fakeList, PLAYSTATION: fakeList, RETROARCH: fakeList },
};

before(async () => {
  db = await openDb({ url: process.env.TEST_DATABASE_URL });
  app = await buildApp({
    db,
    mailer: { sendReset: async (_to, link) => { lastLink = link; } },
    jwtSecret: randomBytes(32).toString('hex'),
    tokenKey: randomBytes(32).toString('hex'),
    authLimit: 1000,
    providers,
  });
});
after(async () => {
  await app.close();
  await db.close();
});

const call = (method, url, payload, token) =>
  app.inject({ method, url, payload, headers: token ? { authorization: `Bearer ${token}` } : {} });

let counter = 0;
async function newUser() {
  const email = `teste${Date.now()}${counter++}@exemplo.com`;
  const response = await call('POST', '/auth/register', { name: 'Ana', email, password: 'senha-de-teste' });
  assert.equal(response.statusCode, 201);
  return { email, token: response.json().token };
}

test('cadastro e login', async () => {
  const { email } = await newUser();
  const again = await call('POST', '/auth/register', { name: 'Ana', email: email.toUpperCase(), password: 'senha-de-teste' });
  assert.equal(again.statusCode, 409);
  assert.equal((await call('POST', '/auth/login', { email, password: 'senha-de-teste' })).statusCode, 200);
  assert.equal((await call('POST', '/auth/login', { email, password: 'senha-errada' })).statusCode, 401);
  assert.equal((await call('POST', '/auth/login', { email: 'ninguem@exemplo.com', password: 'senha-errada' })).statusCode, 401);
  assert.equal((await call('POST', '/auth/register', { name: ' ', email: 'x', password: '1' })).statusCode, 400);
});

test('recuperação de senha vale uma vez e derruba a sessão antiga', async () => {
  const { email, token } = await newUser();
  assert.equal((await call('POST', '/auth/forgot', { email: 'ninguem@exemplo.com' })).statusCode, 204);
  assert.equal((await call('POST', '/auth/forgot', { email })).statusCode, 204);
  const reset = lastLink.split('#')[1];
  assert.equal((await call('POST', '/auth/reset', { token: reset, password: 'outra-senha-teste' })).statusCode, 204);
  assert.equal((await call('POST', '/auth/reset', { token: reset, password: 'mais-uma-senha' })).statusCode, 400);
  assert.equal((await call('GET', '/me', undefined, token)).statusCode, 401);
  assert.equal((await call('POST', '/auth/login', { email, password: 'outra-senha-teste' })).statusCode, 200);
});

test('rotas protegidas exigem login', async () => {
  assert.equal((await call('GET', '/connections')).statusCode, 401);
  assert.equal((await call('GET', '/achievements/XBOX', undefined, 'invalido')).statusCode, 401);
});

test('conectar loja grava o token cifrado e isola cada usuário', async () => {
  const ana = await newUser();
  const bia = await newUser();
  const connected = await call('POST', '/connections/PLAYSTATION', { credential: 'token-falso-123' }, ana.token);
  assert.deepEqual(connected.json(), { store: 'PLAYSTATION', connected: true, achievements: 13, platinums: 1 });
  const { rows } = await db.query(
    'SELECT credential_enc FROM connections JOIN users ON users.id = user_id WHERE email = $1', [ana.email]);
  assert.ok(!rows[0].credential_enc.includes('token-falso-123'));
  assert.equal((await call('POST', '/connections/PLAYSTATION/sync', undefined, ana.token)).statusCode, 200);
  assert.equal((await call('GET', '/achievements/PLAYSTATION', undefined, ana.token)).json().length, 2);
  assert.equal((await call('GET', '/achievements/PLAYSTATION', undefined, bia.token)).json().length, 0);
  assert.equal((await call('POST', '/connections/STEAM', { credential: 'x' }, ana.token)).statusCode, 400);
});

test('chave recusada pela loja não grava nada nem derruba o login', async () => {
  const { token } = await newUser();
  const response = await call('POST', '/connections/XBOX', { credential: 'chave-ruim' }, token);
  assert.equal(response.statusCode, 422);
  assert.equal(response.json().error, 'A loja recusou a chave.');
  assert.ok((await call('GET', '/connections', undefined, token)).json().every((c) => !c.connected));
});

const log = `TrophyNX scan log - 2026-12-08 12:00:00 UTC

== Resumo [2/30]
User: x

== Celeste Classic [3/10]
Title ID 01002B30028F6000

== Hades [5/5]
`;

test('importa o log.txt do TrophyNX e mantém o jogo manual', async () => {
  const { token } = await newUser();
  assert.equal((await call('POST', '/games/manual', { title: 'Celeste', unlocked: 11, total: 10 }, token)).statusCode, 400);
  assert.equal((await call('POST', '/games/manual', { title: 'À mão', unlocked: 3, total: 10 }, token)).statusCode, 200);
  await call('POST', '/import/switch', { content: log }, token);
  const imported = await call('POST', '/import/switch', { content: log }, token);
  assert.deepEqual(imported.json(), { store: 'NINTENDO', connected: true, achievements: 11, platinums: 1 });
  const games = (await call('GET', '/achievements/NINTENDO', undefined, token)).json();
  assert.deepEqual(games.map((g) => g.title), ['À mão', 'Celeste Classic', 'Hades']);
  assert.equal((await call('POST', '/import/switch', { content: 'qualquer coisa' }, token)).statusCode, 422);
});

test('importa o unlocks.json quando não há log.txt', async () => {
  const { token } = await newUser();
  const content = JSON.stringify({ '01007EF00011E000/a': 1, '01007EF00011E000/b': 2, 'global/c': 3 });
  assert.equal((await call('POST', '/import/switch', { content }, token)).json().achievements, 2);
});

test('lê a resposta do RetroAchievements e do OpenXBL', async () => {
  const reply = (body, status = 200) => async () => ({ ok: status < 400, status, json: async () => body });
  const retro = createProviders({ fetch: reply({ Total: 1, Results: [{ Title: 'Sonic', NumAwarded: 4, MaxPossible: 4 }] }) });
  const [sonic] = await retro.RETROARCH({ credential: 'k', username: 'u' });
  assert.deepEqual([sonic.title, sonic.unlocked, sonic.total, sonic.platinum], ['Sonic', 4, 4, true]);
  const xbox = createProviders({ fetch: reply({ titles: [{ name: 'Halo', achievement: { currentAchievements: 7, totalAchievements: 0 } }] }) });
  const [halo] = await xbox.XBOX({ credential: 'k' });
  assert.deepEqual([halo.title, halo.unlocked, halo.total, halo.platinum], ['Halo', 7, 0, false]);
  const denied = createProviders({ fetch: reply({}, 401) });
  await assert.rejects(denied.XBOX({ credential: 'k' }), ProviderError);
});

test('excluir a conta apaga tudo', async () => {
  const { email, token } = await newUser();
  await call('POST', '/connections/XBOX', { credential: 'chave-falsa' }, token);
  const { rows: [{ id }] } = await db.query('SELECT id FROM users WHERE email = $1', [email]);
  assert.equal((await call('DELETE', '/me', undefined, token)).statusCode, 204);
  for (const table of ['connections', 'games']) {
    assert.equal((await db.query(`SELECT 1 FROM ${table} WHERE user_id = $1`, [id])).rows.length, 0);
  }
  assert.equal((await call('GET', '/me', undefined, token)).statusCode, 401);
});

test('biblioteca junta plataformas, estima o status e aceita marcação à mão', async () => {
  const { token } = await newUser();
  await call('POST', '/connections/XBOX', { credential: 'chave-falsa' }, token);
  await call('POST', '/connections/PLAYSTATION', { credential: 'token-falso' }, token);
  const library = async () => (await call('GET', '/library', undefined, token)).json();
  const [first] = (await library()).filter((g) => g.copies.length === 2);
  assert.deepEqual(first.copies.map((c) => [c.store, c.status]), [['XBOX', 'NEVER'], ['PLAYSTATION', 'COMPLETE']]);
  assert.equal(first.image, 'https://exemplo.com/a.png');

  const xbox = first.copies[0];
  assert.equal((await call('PUT', `/games/${xbox.id}/status`, { status: 'STOPPED' }, token)).statusCode, 204);
  await call('POST', '/connections/XBOX/sync', undefined, token);
  const synced = (await library()).find((g) => g.copies.length === 2).copies[0];
  assert.equal(synced.status, 'STOPPED');
  await call('PUT', `/games/${synced.id}/status`, { status: 'AUTO' }, token);
  assert.equal((await library()).find((g) => g.copies.length === 2).copies[0].status, 'NEVER');

  const list = await call('GET', `/games/${synced.id}/achievements`, undefined, token);
  assert.equal(list.json().items[0].name, 'Primeira');
  const other = await newUser();
  assert.equal((await call('GET', `/games/${synced.id}/achievements`, undefined, other.token)).statusCode, 404);
  assert.equal((await call('PUT', `/games/${synced.id}/status`, { status: 'PLAYING' }, other.token)).statusCode, 404);
});

test('status vem da última atividade', () => {
  const now = Date.parse('2026-06-30T00:00:00Z');
  const status = (extra) => gameStatus({ unlocked: 1, total: 10, last_played: null, mark: null, ...extra }, now);
  assert.equal(status({ last_played: '2026-06-20T00:00:00Z' }), 'PLAYING');
  assert.equal(status({ last_played: '2026-01-01T00:00:00Z' }), 'STOPPED');
  assert.equal(status({}), 'STARTED');
  assert.equal(status({ unlocked: 0 }), 'NEVER');
  assert.equal(status({ unlocked: 10, mark: 'STOPPED' }), 'COMPLETE');
});

test('lista de desejos: sem repetir e só da própria pessoa', async () => {
  const ana = await newUser();
  const bia = await newUser();
  const added = await call('POST', '/wishlist', { title: ' Hollow ', store: 'NINTENDO' }, ana.token);
  assert.equal(added.statusCode, 201);
  const [wish] = added.json();
  assert.equal(wish.title, 'Hollow');
  assert.equal((await call('POST', '/wishlist', { title: 'hollow', store: 'NINTENDO' }, ana.token)).statusCode, 409);
  await call('DELETE', `/wishlist/${wish.id}`, undefined, bia.token);
  assert.equal((await call('GET', '/wishlist', undefined, ana.token)).json().length, 1);
  await call('DELETE', `/wishlist/${wish.id}`, undefined, ana.token);
  assert.equal((await call('GET', '/wishlist', undefined, ana.token)).json().length, 0);
});

test('perfil: guarda apelido, personagem e foto', async () => {
  const { token } = await newUser();
  const save = (extra) => call('PUT', '/me', { name: 'Ana', nickname: 'aninha', avatar: 'raposa', ...extra }, token);
  assert.equal((await save({ photo: '/9j/4AAQSkZJRg==' })).json().photo, '/9j/4AAQSkZJRg==');
  const kept = (await save({ avatar: 'photo' })).json();
  assert.deepEqual([kept.nickname, kept.avatar, kept.photo], ['aninha', 'photo', '/9j/4AAQSkZJRg==']);
  assert.equal((await save({ photo: '' })).json().photo, '');
  assert.equal((await save({ photo: 'iVBORw0KGgo=' })).statusCode, 400);
  assert.equal((await save({ avatar: '../x' })).statusCode, 400);
});

test('calendário: junta os dias da última partida e a marcação de hoje', async () => {
  const { token } = await newUser();
  await call('POST', '/connections/XBOX', { credential: 'chave' }, token);
  const [first] = (await call('GET', '/library', undefined, token)).json();
  assert.equal((await call('POST', `/games/${first.copies[0].id}/played`, undefined, token)).statusCode, 204);
  const month = dayOf(new Date()).slice(0, 7);
  const days = (await call('GET', `/calendar?month=${month}`, undefined, token)).json();
  const today = days.find((item) => item.day === dayOf(new Date()));
  assert.ok(today.games.some((item) => item.store === 'XBOX' && item.title === first.title));
  assert.equal((await call('GET', '/calendar?month=ontem', undefined, token)).statusCode, 400);
});

test('amigos: convite precisa de aceite; ranking e perfil não mostram e-mail', async () => {
  const ana = (await newUser()).token;
  const bia = (await newUser()).token;
  const eva = (await newUser()).token;
  await call('POST', '/connections/PLAYSTATION', { credential: 'chave' }, bia);
  const code = async (token) => (await call('GET', '/friends', undefined, token)).json().code;
  assert.equal((await call('POST', '/friends', { code: await code(ana) }, ana)).statusCode, 400);
  assert.equal((await call('POST', '/friends', { code: 'NAOEXISTE' }, ana)).statusCode, 404);
  assert.equal((await call('POST', '/friends', { code: (await code(bia)).toLowerCase() }, ana)).statusCode, 201);
  const [request] = (await call('GET', '/friends', undefined, bia)).json().requests;
  // Antes do aceite ninguém vê nada.
  assert.equal((await call('GET', `/friends/${request.id}`, undefined, bia)).statusCode, 404);
  assert.equal((await call('POST', `/friends/${request.id}/accept`, undefined, eva)).statusCode, 404);
  assert.equal((await call('POST', `/friends/${request.id}/accept`, undefined, bia)).statusCode, 204);

  const [friend] = (await call('GET', '/friends', undefined, ana)).json().friends;
  const page = await call('GET', `/friends/${friend.id}`, undefined, ana);
  assert.ok(page.json().games.length > 0);
  assert.ok(!page.body.includes('@'));
  assert.equal((await call('GET', `/friends/${friend.id}`, undefined, eva)).statusCode, 404);

  const ranking = await call('GET', '/ranking', undefined, ana);
  assert.equal(ranking.json().length, 2);
  assert.equal(ranking.json().filter((item) => item.me).length, 1);
  assert.ok(ranking.json().find((item) => !item.me).achievements > 0);
  assert.ok(!ranking.body.includes('@'));

  await call('DELETE', `/friends/${friend.id}`, undefined, ana);
  assert.equal((await call('GET', '/ranking', undefined, ana)).json().length, 1);
});

test('sessão: token antigo ganha um novo; token recente não', async () => {
  const { token } = await newUser();
  assert.equal((await call('GET', '/me', undefined, token)).headers['x-token'], undefined);
  const { sub, v } = app.jwt.decode(token);
  const old = app.jwt.sign({ sub, v, iat: Math.floor(Date.now() / 1000) - 3 * 86_400 });
  const fresh = (await call('GET', '/me', undefined, old)).headers['x-token'];
  assert.ok(fresh);
  assert.equal((await call('GET', '/me', undefined, fresh)).statusCode, 200);
});
