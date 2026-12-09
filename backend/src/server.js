import { buildApp } from './app.js';
import { seedFlags } from './admin.js';
import { openDb } from './db.js';
import { createMailer } from './mailer.js';
import { createFirebase } from './firebase.js';
import { createProviders } from './providers.js';

const env = process.env;
const production = env.NODE_ENV === 'production';
if (production && !env.DATABASE_URL) throw new Error('Defina DATABASE_URL em produção.');

const db = await openDb({ url: env.DATABASE_URL, dataDir: env.DATA_DIR || './.data' });
await seedFlags(db);
const app = await buildApp({
  adminToken: env.ADMIN_TOKEN,
  db,
  providers: createProviders({ steamKey: env.STEAM_API_KEY }),
  firebase: await createFirebase({ serviceAccount: env.FIREBASE_SERVICE_ACCOUNT }),
  mailer: await createMailer({ smtpUrl: env.SMTP_URL, from: env.MAIL_FROM, production }),
  jwtSecret: env.JWT_SECRET,
  tokenKey: env.TOKEN_KEY,
  appUrl: env.APP_URL || env.RENDER_EXTERNAL_URL || 'http://localhost:3000',
  trustProxy: env.TRUST_PROXY === 'true',
  logger: true,
});
app.addHook('onClose', () => db.close());
for (const signal of ['SIGINT', 'SIGTERM']) process.once(signal, () => app.close().then(() => process.exit(0)));
await app.listen({ port: Number(env.PORT || 3000), host: env.HOST || '127.0.0.1' });
