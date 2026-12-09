import assert from 'node:assert/strict';
import { randomBytes } from 'node:crypto';
import { after, before, test } from 'node:test';
import { buildApp } from '../src/app.js';
import { openDb } from '../src/db.js';
import { notify } from '../src/progress.js';

let db, app;
const sent = [];
const tokens = { 'token-google-ana': { uid: 'u-ana', email: 'ana.social@exemplo.com', verified: true, name: 'Ana Social' } };
const firebase = {
  enabled: true,
  verifyIdToken: async (token) => {
    if (!tokens[token]) throw new Error('inválido');
    return tokens[token];
  },
  // O token que começa com "morto" simula um aparelho desinstalado.
  send: async (list, message) => {
    sent.push({ list, message });
    return list.filter((item) => item.startsWith('morto'));
  },
};

before(async () => {
  db = await openDb({ url: process.env.TEST_DATABASE_URL });
  app = await buildApp({
    db, firebase,
    mailer: { sendReset: async () => {} },
    jwtSecret: randomBytes(32).toString('hex'),
    tokenKey: randomBytes(32).toString('hex'),
    authLimit: 1000,
    providers: { achievements: {} },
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

test('login social cria a conta, volta na mesma e recusa token falso', async () => {
  const first = await call('POST', '/auth/social', { idToken: 'token-google-ana-----------' });
  assert.equal(first.status, 401);
  tokens['token-google-ana-----------'] = tokens['token-google-ana'];
  const created = await call('POST', '/auth/social', { idToken: 'token-google-ana-----------' });
  assert.equal(created.status, 201);
  assert.equal(created.body.name, 'Ana Social');
  const again = await call('POST', '/auth/social', { idToken: 'token-google-ana-----------' });
  assert.equal(again.status, 200);
  assert.equal((await call('GET', '/me', undefined, again.body.token)).body.email, 'ana.social@exemplo.com');
});

test('login social não toma uma conta de senha que já existe', async () => {
  await call('POST', '/auth/register', { name: 'Bia', email: 'bia.senha@exemplo.com', password: 'senha-de-teste' });
  tokens['token-google-bia-----------'] = { uid: 'u-bia', email: 'bia.senha@exemplo.com', verified: true, name: 'Bia' };
  assert.equal((await call('POST', '/auth/social', { idToken: 'token-google-bia-----------' })).status, 409);
  tokens['token-sem-email-----------'] = { uid: 'u-x', email: 'x@exemplo.com', verified: false, name: '' };
  assert.equal((await call('POST', '/auth/social', { idToken: 'token-sem-email-----------' })).status, 400);
});

test('push: registra o aparelho, envia só notificação nova e esquece aparelho morto', async () => {
  const { body: { token } } = await call('POST', '/auth/register', { name: 'Caio', email: 'caio.push@exemplo.com', password: 'senha-de-teste' });
  const { id } = (await db.query("SELECT id FROM users WHERE email = 'caio.push@exemplo.com'")).rows[0];
  assert.equal((await call('PUT', '/devices', { token: 'aparelho-vivo-1234567890', platform: 'android' }, token)).status, 204);
  assert.equal((await call('PUT', '/devices', { token: 'morto-aparelho-1234567890', platform: 'ios' }, token)).status, 204);

  await notify(db, id, 'REMINDER', 'Sua meta vence amanhã.', 'push-1');
  await new Promise((resolve) => setTimeout(resolve, 100));
  assert.equal(sent.length, 1);
  assert.deepEqual(sent[0].list.sort(), ['aparelho-vivo-1234567890', 'morto-aparelho-1234567890']);
  assert.equal(sent[0].message.body, 'Sua meta vence amanhã.');
  const left = await db.query('SELECT token FROM devices WHERE user_id = $1', [id]);
  assert.deepEqual(left.rows.map((row) => row.token), ['aparelho-vivo-1234567890']);

  // Repetida (mesmo dedupe) não vira push de novo.
  await notify(db, id, 'REMINDER', 'Sua meta vence amanhã.', 'push-1');
  await new Promise((resolve) => setTimeout(resolve, 100));
  assert.equal(sent.length, 1);

  assert.equal((await call('DELETE', '/devices', { token: 'aparelho-vivo-1234567890' }, token)).status, 204);
  assert.equal((await db.query('SELECT 1 FROM devices WHERE user_id = $1', [id])).rows.length, 0);
});

test('sem Firebase configurado, o login social avisa e o resto segue', async () => {
  const bare = await buildApp({ db, mailer: { sendReset: async () => {} }, jwtSecret: randomBytes(32).toString('hex'), tokenKey: randomBytes(32).toString('hex'), authLimit: 1000, providers: { achievements: {} } });
  const response = await bare.inject({ method: 'POST', url: '/auth/social', payload: { idToken: 'x'.repeat(30) } });
  assert.equal(response.statusCode, 503);
  await bare.close();
});
