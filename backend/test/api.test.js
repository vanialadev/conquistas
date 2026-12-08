import assert from 'node:assert/strict';
import { randomBytes } from 'node:crypto';
import { after, before, test } from 'node:test';
import { buildApp } from '../src/app.js';
import { openDb } from '../src/db.js';
import { createProviders, ProviderError } from '../src/providers.js';

let db, app, lastLink;

// Fontes falsas: os testes nunca chamam Xbox, PSN ou RetroAchievements de verdade.
const fake = async ({ credential }) => {
  if (credential === 'chave-ruim') throw new ProviderError('A loja recusou a chave.');
  return [{ title: 'Jogo A', unlocked: 10, total: 10, platinum: true }, { title: 'Jogo B', unlocked: 3, total: 20, platinum: false }];
};
const providers = { XBOX: fake, PLAYSTATION: fake, RETROARCH: fake };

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
  assert.deepEqual(await retro.RETROARCH({ credential: 'k', username: 'u' }), [{ title: 'Sonic', unlocked: 4, total: 4, platinum: true }]);
  const xbox = createProviders({ fetch: reply({ titles: [{ name: 'Halo', achievement: { currentAchievements: 7, totalAchievements: 0 } }] }) });
  assert.deepEqual(await xbox.XBOX({ credential: 'k' }), [{ title: 'Halo', unlocked: 7, total: 0, platinum: false }]);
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
