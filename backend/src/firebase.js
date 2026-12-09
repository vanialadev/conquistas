// Firebase no servidor: confere o login do Google/Apple e envia push (FCM).
// Sem FIREBASE_SERVICE_ACCOUNT, tudo isso fica desligado e o resto do app funciona normal.
const DEAD = ['messaging/registration-token-not-registered', 'messaging/invalid-registration-token'];

/** A chave de serviço pode vir como JSON ou em base64 (mais fácil de colar em variável de ambiente). */
const parse = (value) => JSON.parse(value.trim().startsWith('{') ? value : Buffer.from(value, 'base64').toString('utf8'));

export async function createFirebase({ serviceAccount } = {}) {
  if (!serviceAccount) return { enabled: false };
  const { initializeApp, cert } = await import('firebase-admin/app');
  const { getAuth } = await import('firebase-admin/auth');
  const { getMessaging } = await import('firebase-admin/messaging');
  const app = initializeApp({ credential: cert(parse(serviceAccount)) });
  return {
    enabled: true,
    async verifyIdToken(token) {
      const decoded = await getAuth(app).verifyIdToken(token);
      // O Facebook só devolve e-mail já confirmado por ele, mas o Firebase não marca isso no token.
      const verified = decoded.email_verified === true || decoded.firebase?.sign_in_provider === 'facebook.com';
      return { uid: decoded.uid, email: decoded.email ?? '', verified, name: decoded.name ?? '' };
    },
    /** Devolve os códigos de aparelho que não existem mais, para o servidor esquecer. */
    async send(tokens, { title, body }) {
      const result = await getMessaging(app).sendEachForMulticast({ tokens, notification: { title, body }, android: { priority: 'high' } });
      return tokens.filter((_, index) => DEAD.includes(result.responses[index].error?.code));
    },
  };
}
