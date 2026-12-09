import assert from 'node:assert/strict';
import { randomBytes } from 'node:crypto';
import { after, before, test } from 'node:test';
import { buildApp } from '../src/app.js';
import { dayOf } from '../src/community.js';
import { openDb } from '../src/db.js';
import { levelOf, xpForLevel } from '../src/progress.js';

let db, app;
// Quanto a loja falsa vai devolver em cada sincronização.
let unlocked = 5;
const list = async () => [{ name: 'Primeira', unlocked: true, image: '' }, { name: 'Segunda', unlocked: false, image: '' }];
const games = async () => [{ title: 'Jogo C', unlocked, total: 10, platinum: unlocked === 10, externalId: 'c', lastPlayed: unlocked === 10 ? new Date().toISOString() : null }];
const store = async () => Object.assign(await games(), { score: { gamerscore: unlocked * 1000 } });

before(async () => {
  db = await openDb({ url: process.env.TEST_DATABASE_URL });
  app = await buildApp({
    db,
    mailer: { sendReset: async () => {} },
    jwtSecret: randomBytes(32).toString('hex'),
    tokenKey: randomBytes(32).toString('hex'),
    authLimit: 1000,
    providers: { XBOX: store, PLAYSTATION: store, RETROARCH: store, achievements: { XBOX: list } },
  });
});
after(async () => {
  await app.close();
  await db.close();
});

const call = async (method, url, payload, token) => {
  const response = await app.inject({ method, url, payload, headers: token ? { authorization: `Bearer ${token}` } : {} });
  return { status: response.statusCode, body: response.body ? response.json() : null };
};

let counter = 0;
async function newUser(name) {
  const email = `nivel${Date.now()}${counter++}@exemplo.com`;
  return (await call('POST', '/auth/register', { name, email, password: 'senha-de-teste' })).body.token;
}

test('níveis seguem a tabela de pontos', () => {
  assert.equal(levelOf(0).level, 1);
  assert.equal(levelOf(99).level, 1);
  assert.equal(levelOf(100).level, 2);
  assert.equal(levelOf(xpForLevel(10)).title, 'Caçador');
});

test('jogar rende XP, fecha missões e metas, e vira notificação e mural', async () => {
  const ana = await newUser('Ana');
  const bia = await newUser('Bia');
  const code = (await call('GET', '/friends', undefined, bia)).body.code;
  await call('POST', '/friends', { code }, ana);
  const invite = (await call('GET', '/friends', undefined, bia)).body.requests[0];
  assert.match((await call('GET', '/notifications', undefined, bia)).body[0].message, /Ana quer ser seu amigo/);
  await call('POST', `/friends/${invite.id}/accept`, undefined, bia);

  unlocked = 5;
  await call('POST', '/connections/XBOX', { credential: 'chave' }, ana);
  assert.deepEqual((await call('GET', '/feed', undefined, ana)).body, []);
  const start = (await call('GET', '/progress', undefined, ana)).body;
  assert.deepEqual(start.quests.map((quest) => quest.done), [true, false, false]);
  assert.equal(start.streak, 1);

  const game = (await call('GET', '/suggestions', undefined, ana)).body[0];
  assert.equal(game.title, 'Jogo C');
  assert.equal((await call('POST', '/goals', { gameId: game.id, days: 0 }, ana)).status, 400);
  assert.equal((await call('POST', '/goals', { gameId: game.id, days: 366 }, ana)).status, 400);
  assert.equal((await call('POST', '/goals', { gameId: game.id, days: 1 }, bia)).status, 404);
  assert.equal((await call('POST', '/goals', { gameId: game.id, days: 1 }, ana)).status, 201);
  await call('GET', '/goals', undefined, ana);

  unlocked = 10;
  await call('POST', '/connections/XBOX/sync', undefined, ana);
  const end = (await call('GET', '/progress', undefined, ana)).body;
  assert.deepEqual(end.quests.map((quest) => quest.done), [true, true, true]);
  assert.ok(end.level > start.level);
  assert.equal((await call('GET', '/goals', undefined, ana)).body[0].done, true);

  const types = (await call('GET', '/notifications', undefined, ana)).body.map((item) => item.type);
  for (const type of ['FRIEND', 'REMINDER', 'GOAL', 'LEVEL']) assert.ok(types.includes(type), type);
  await call('POST', '/notifications/read', undefined, ana);
  assert.equal((await call('GET', '/progress', undefined, ana)).body.unread, 0);

  const feed = (await call('GET', '/feed', undefined, bia)).body;
  const completed = feed.find((item) => item.type === 'COMPLETED');
  assert.equal(completed.person.name, 'Ana');
  assert.equal((await call('PUT', `/feed/${completed.id}/reaction`, { reaction: 'FIRE' }, bia)).status, 204);
  assert.equal((await call('PUT', `/feed/${completed.id}/reaction`, { reaction: 'FIRE' }, ana)).status, 404);
  assert.equal((await call('PUT', `/feed/${completed.id}/reaction`, { reaction: 'FIRE' }, await newUser('Caio'))).status, 404);
  assert.match((await call('GET', '/notifications', undefined, ana)).body[0].message, /Bia reagiu/);

  const recap = (await call('GET', `/recap?period=${dayOf(new Date()).slice(0, 4)}`, undefined, ana)).body;
  assert.deepEqual([recap.days, recap.achievements, recap.completed, recap.topGame], [1, 5, 1, 'Jogo C']);

  assert.equal((await call('DELETE', '/me', undefined, ana)).status, 204);
  assert.deepEqual((await call('GET', '/feed', undefined, bia)).body, []);
});

test('jogo preenchido à mão não rende XP', async () => {
  const token = await newUser('Dani');
  const before = (await call('GET', '/progress', undefined, token)).body.xp;
  await call('POST', '/games/manual', { title: 'Inventado', unlocked: 1000, total: 1000 }, token);
  assert.equal((await call('GET', '/progress', undefined, token)).body.xp, before);
});

test('pontuação da loja, evolução, comparação e aviso de amigo', async () => {
  const eva = await newUser('Eva');
  const gil = await newUser('Gil');
  const code = (await call('GET', '/friends', undefined, gil)).body.code;
  await call('POST', '/friends', { code }, eva);
  const { id: evaId } = (await call('GET', '/friends', undefined, gil)).body.requests[0];
  await call('POST', `/friends/${evaId}/accept`, undefined, gil);
  const { id: gilId } = (await call('GET', '/friends', undefined, eva)).body.friends[0];

  unlocked = 5;
  await call('POST', '/connections/XBOX', { credential: 'chave' }, eva);
  await call('POST', '/connections/XBOX', { credential: 'chave' }, gil);
  const xbox = (await call('GET', '/connections', undefined, eva)).body.find((item) => item.store === 'XBOX');
  assert.equal(xbox.score, '5.000 G');
  const [series] = (await call('GET', '/evolution', undefined, eva)).body;
  assert.deepEqual([series.store, series.unit, series.points.at(-1).value], ['XBOX', 'Gamerscore', 5000]);

  const game = (await call('GET', '/library', undefined, eva)).body[0].copies[0];
  assert.equal((await call('GET', `/games/${game.id}/compare`, undefined, eva)).body[0].name, 'Gil');
  const compared = (await call('GET', `/games/${game.id}/compare/${gilId}`, undefined, eva)).body;
  assert.deepEqual(compared.items[0], { name: 'Primeira', image: '', mine: true, theirs: true });
  assert.equal((await call('GET', `/games/${game.id}/compare/999999`, undefined, eva)).status, 404);

  unlocked = 6;
  await call('POST', '/connections/XBOX/sync', undefined, eva);
  const unlocks = async () => (await call('GET', '/notifications', undefined, gil)).body.filter((item) => item.type === 'FRIEND_UNLOCK');
  assert.match((await unlocks())[0].message, /Eva desbloqueou 1 conquista em Jogo C/);

  assert.equal((await call('PUT', `/friends/${evaId}/notify`, { on: false }, gil)).status, 204);
  assert.equal((await call('GET', `/friends/${evaId}`, undefined, gil)).body.notify, false);
  await call('DELETE', '/connections/XBOX', undefined, eva);
  unlocked = 5;
  await call('POST', '/connections/XBOX', { credential: 'chave' }, eva);
  unlocked = 8;
  await call('POST', '/connections/XBOX/sync', undefined, eva);
  assert.equal((await unlocks()).length, 1);
});
