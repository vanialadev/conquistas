import { randomBytes } from 'node:crypto';
import { readFile } from 'node:fs/promises';
import { hashPassword, sha256, verifyPassword } from './crypto.js';

const email = { type: 'string', maxLength: 254, pattern: '^\\s*[^@\\s]+@[^@\\s]+\\.[^@\\s]+\\s*$' };
const password = { type: 'string', minLength: 8, maxLength: 200 };
const body = (properties) => ({ body: { type: 'object', required: Object.keys(properties), properties } });
const normalize = (value) => value.trim().toLowerCase();

export async function authRoutes(app, { db, mailer, appUrl, authLimit, firebase = { enabled: false } }) {
  const limited = (schema) => ({ schema, config: { rateLimit: { max: authLimit, timeWindow: '1 minute' } } });
  const session = (user) => ({
    name: user.name,
    email: user.email,
    token: app.jwt.sign({ sub: String(user.id), v: user.token_version }),
  });
  // Usado quando o e-mail não existe, para o login levar o mesmo tempo nos dois casos.
  const dummyHash = await hashPassword(randomBytes(16).toString('hex'));
  const resetPage = await readFile(new URL('./reset.html', import.meta.url), 'utf8');

  app.post('/auth/register', limited(body({ name: { type: 'string', pattern: '\\S', maxLength: 80 }, email, password })), async (request, reply) => {
    const { rows } = await db.query(
      `INSERT INTO users (name, email, password_hash) VALUES ($1, $2, $3)
       ON CONFLICT (email) DO NOTHING RETURNING *`,
      [request.body.name.trim(), normalize(request.body.email), await hashPassword(request.body.password)],
    );
    if (!rows.length) return reply.code(409).send({ error: 'Já existe uma conta com esse e-mail.' });
    return reply.code(201).send(session(rows[0]));
  });

  // Entrar com Google ou Apple: o app manda o idToken do Firebase e o servidor confere.
  app.post('/auth/social', limited(body({ idToken: { type: 'string', minLength: 20, maxLength: 4096 } })), async (request, reply) => {
    if (!firebase.enabled) return reply.code(503).send({ error: 'Entrar com Google ou Apple ainda não está ativo.' });
    let identity;
    try {
      identity = await firebase.verifyIdToken(request.body.idToken);
    } catch {
      return reply.code(401).send({ error: 'Não deu para confirmar o login. Tente de novo.' });
    }
    const found = await db.query('SELECT * FROM users WHERE firebase_uid = $1', [identity.uid]);
    if (found.rows.length) return session(found.rows[0]);
    if (!identity.email || !identity.verified) return reply.code(400).send({ error: 'Essa conta não tem um e-mail confirmado.' });
    // Não juntamos com uma conta de senha que já existe: o e-mail dela nunca foi confirmado, então qualquer um poderia ter criado.
    const created = await db.query(
      `INSERT INTO users (name, email, password_hash, firebase_uid) VALUES ($1, $2, $3, $4)
       ON CONFLICT (email) DO NOTHING RETURNING *`,
      [(identity.name || identity.email.split('@')[0]).trim().slice(0, 80), normalize(identity.email), await hashPassword(randomBytes(24).toString('hex')), identity.uid]);
    if (!created.rows.length) return reply.code(409).send({ error: 'Já existe uma conta com esse e-mail. Entre com a senha dela.' });
    return reply.code(201).send(session(created.rows[0]));
  });

  app.post('/auth/login', limited(body({ email, password })), async (request, reply) => {
    const { rows } = await db.query('SELECT * FROM users WHERE email = $1', [normalize(request.body.email)]);
    const ok = await verifyPassword(request.body.password, rows[0]?.password_hash ?? dummyHash);
    if (!rows.length || !ok) return reply.code(401).send({ error: 'E-mail ou senha incorretos.' });
    return session(rows[0]);
  });

  // Responde igual exista ou não a conta, para não revelar quem está cadastrado.
  app.post('/auth/forgot', limited(body({ email })), async (request, reply) => {
    const { rows } = await db.query('SELECT id, email FROM users WHERE email = $1', [normalize(request.body.email)]);
    if (rows.length) {
      const token = randomBytes(32).toString('base64url');
      await db.query('DELETE FROM password_resets WHERE user_id = $1', [rows[0].id]);
      await db.query(
        `INSERT INTO password_resets (token_hash, user_id, expires_at) VALUES ($1, $2, now() + interval '30 minutes')`,
        [sha256(token), rows[0].id],
      );
      // O token vai depois do # para não aparecer nos logs do servidor.
      mailer.sendReset(rows[0].email, `${appUrl}/reset#${token}`)
        .catch((error) => app.log.error(error, 'falha ao enviar e-mail'));
    }
    return reply.code(204).send();
  });

  app.get('/reset', async (request, reply) => reply.type('text/html; charset=utf-8').send(resetPage));

  app.post('/auth/reset', limited(body({ token: { type: 'string', maxLength: 100 }, password })), async (request, reply) => {
    const hash = await hashPassword(request.body.password);
    const done = await db.tx(async (tx) => {
      const { rows } = await tx.query(
        'DELETE FROM password_resets WHERE token_hash = $1 AND expires_at > now() RETURNING user_id',
        [sha256(request.body.token)],
      );
      if (!rows.length) return false;
      // Subir token_version derruba as sessões abertas.
      await tx.query('UPDATE users SET password_hash = $1, token_version = token_version + 1 WHERE id = $2', [hash, rows[0].user_id]);
      return true;
    });
    if (!done) return reply.code(400).send({ error: 'Link inválido ou vencido. Peça outro no app.' });
    return reply.code(204).send();
  });
}
