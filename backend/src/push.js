// Aparelhos da pessoa e envio de push. O push é um extra: nunca derruba quem chamou.
export const makePusher = (db, firebase) => async (userId, message) => {
  try {
    const { rows } = await db.query('SELECT token FROM devices WHERE user_id = $1', [userId]);
    if (!rows.length) return;
    const dead = await firebase.send(rows.map((row) => row.token), { title: 'Conquistas', body: message });
    for (const token of dead) await db.query('DELETE FROM devices WHERE token = $1', [token]);
  } catch {
    // sem push desta vez; a notificação continua na central
  }
};

export function pushRoutes(app, { db }) {
  const token = { type: 'string', minLength: 20, maxLength: 4096 };
  app.put('/devices', {
    schema: { body: { type: 'object', required: ['token', 'platform'], properties: { token, platform: { type: 'string', enum: ['android', 'ios'] } } } },
  }, async ({ account, body }, reply) => {
    // O mesmo aparelho pode trocar de conta: o código passa para quem entrou por último.
    await db.query(
      `INSERT INTO devices (user_id, token, platform) VALUES ($1, $2, $3)
       ON CONFLICT (token) DO UPDATE SET user_id = $1, platform = $3, updated_at = now()`, [account.id, body.token, body.platform]);
    return reply.code(204).send();
  });

  app.delete('/devices', {
    schema: { body: { type: 'object', required: ['token'], properties: { token } } },
  }, async ({ account, body }, reply) => {
    await db.query('DELETE FROM devices WHERE user_id = $1 AND token = $2', [account.id, body.token]);
    return reply.code(204).send();
  });
}
