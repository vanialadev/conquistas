import { readFile } from 'node:fs/promises';
import fastifyJwt from '@fastify/jwt';
import rateLimit from '@fastify/rate-limit';
import Fastify from 'fastify';
import { adminRoutes } from './admin.js';
import { authRoutes } from './auth.js';
import { tokenVault } from './crypto.js';
import { libraryRoutes } from './library.js';
import { createProviders } from './providers.js';
import { makePusher } from './push.js';
import { setPusher } from './progress.js';

export async function buildApp({ db, mailer, jwtSecret, tokenKey, appUrl = 'http://localhost:3000', authLimit = 10, logger = false, trustProxy = false, providers = createProviders(), firebase = { enabled: false }, adminToken = '' }) {
  if (!jwtSecret || jwtSecret.length < 32) throw new Error('JWT_SECRET precisa ter pelo menos 32 caracteres (rode: npm run setup).');
  const vault = tokenVault(tokenKey);
  setPusher(firebase.enabled ? makePusher(db, firebase) : null);
  const app = Fastify({ logger, trustProxy, bodyLimit: 64 * 1024 });

  app.setErrorHandler((error, request, reply) => {
    if (error.validation) return reply.code(400).send({ error: 'Confira os dados enviados.' });
    if (error.statusCode === 429) return reply.code(429).send({ error: 'Muitas tentativas. Espere um minuto.' });
    if (error.statusCode < 500) return reply.code(error.statusCode).send({ error: 'Requisição inválida.' });
    request.log.error(error);
    return reply.code(500).send({ error: 'Algo deu errado. Tente de novo.' });
  });

  await app.register(fastifyJwt, { secret: jwtSecret, sign: { expiresIn: '30d' } });
  await app.register(rateLimit, { global: false });
  const privacy = await readFile(new URL('./privacy.html', import.meta.url), 'utf8');
  app.get('/privacidade', async (request, reply) => reply.type('text/html; charset=utf-8').send(privacy));
  app.get('/health', async () => ({ ok: true }));
  await app.register(authRoutes, { db, mailer, appUrl, authLimit, firebase });
  await adminRoutes(app, { db, token: adminToken });
  await app.register(libraryRoutes, { db, vault, providers });
  return app;
}
