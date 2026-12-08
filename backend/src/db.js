// Com DATABASE_URL usa um PostgreSQL de verdade. Sem ela, usa o PGlite (Postgres embutido) para desenvolver e testar.
const SCHEMA = `
CREATE TABLE IF NOT EXISTS users (
  id            integer GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  name          text NOT NULL,
  email         text NOT NULL UNIQUE,
  password_hash text NOT NULL,
  token_version integer NOT NULL DEFAULT 0,
  created_at    timestamptz NOT NULL DEFAULT now()
);
CREATE TABLE IF NOT EXISTS connections (
  user_id        integer NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  store          text NOT NULL,
  credential_enc text NOT NULL,
  username       text NOT NULL DEFAULT '',
  connected_at   timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (user_id, store)
);
CREATE TABLE IF NOT EXISTS games (
  id       integer GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  user_id  integer NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  store    text NOT NULL,
  title    text NOT NULL,
  unlocked integer NOT NULL,
  total    integer NOT NULL,
  manual   boolean NOT NULL DEFAULT false
);
ALTER TABLE games ADD COLUMN IF NOT EXISTS platinum boolean NOT NULL DEFAULT false;
CREATE INDEX IF NOT EXISTS games_user_store ON games (user_id, store);
CREATE TABLE IF NOT EXISTS password_resets (
  token_hash text PRIMARY KEY,
  user_id    integer NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  expires_at timestamptz NOT NULL
);
`;

export async function openDb({ url, dataDir } = {}) {
  const db = url ? await postgres(url) : await embedded(dataDir);
  await db.exec(SCHEMA);
  return db;
}

async function postgres(url) {
  const { default: pg } = await import('pg');
  const pool = new pg.Pool({ connectionString: url });
  return {
    query: (text, params) => pool.query(text, params),
    exec: (text) => pool.query(text),
    async tx(fn) {
      const client = await pool.connect();
      try {
        await client.query('BEGIN');
        const result = await fn(client);
        await client.query('COMMIT');
        return result;
      } catch (error) {
        await client.query('ROLLBACK');
        throw error;
      } finally {
        client.release();
      }
    },
    close: () => pool.end(),
  };
}

async function embedded(dataDir) {
  const { PGlite } = await import('@electric-sql/pglite');
  const lite = await PGlite.create(dataDir);
  return {
    query: (text, params) => lite.query(text, params),
    exec: (text) => lite.exec(text),
    tx: (fn) => lite.transaction(fn),
    close: () => lite.close(),
  };
}
