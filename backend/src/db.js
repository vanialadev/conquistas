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
ALTER TABLE users ADD COLUMN IF NOT EXISTS nickname text NOT NULL DEFAULT '';
ALTER TABLE users ADD COLUMN IF NOT EXISTS avatar text NOT NULL DEFAULT '';
ALTER TABLE users ADD COLUMN IF NOT EXISTS photo text NOT NULL DEFAULT '';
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
ALTER TABLE games ADD COLUMN IF NOT EXISTS external_id text NOT NULL DEFAULT '';
ALTER TABLE games ADD COLUMN IF NOT EXISTS service text NOT NULL DEFAULT '';
ALTER TABLE games ADD COLUMN IF NOT EXISTS image text NOT NULL DEFAULT '';
ALTER TABLE games ADD COLUMN IF NOT EXISTS last_played timestamptz;
-- Status escolhido à mão. Fica fora de games para sobreviver às sincronizações.
CREATE TABLE IF NOT EXISTS game_marks (
  user_id integer NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  store   text NOT NULL,
  title   text NOT NULL,
  status  text NOT NULL,
  PRIMARY KEY (user_id, store, title)
);
CREATE TABLE IF NOT EXISTS wishlist (
  id         integer GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  user_id    integer NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  store      text NOT NULL,
  title      text NOT NULL,
  created_at timestamptz NOT NULL DEFAULT now()
);
ALTER TABLE users ADD COLUMN IF NOT EXISTS friend_code text;
CREATE UNIQUE INDEX IF NOT EXISTS users_friend_code ON users (friend_code);
ALTER TABLE connections ADD COLUMN IF NOT EXISTS play_minutes integer;
CREATE TABLE IF NOT EXISTS friendships (
  requester_id integer NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  addressee_id integer NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  accepted     boolean NOT NULL DEFAULT false,
  PRIMARY KEY (requester_id, addressee_id)
);
CREATE TABLE IF NOT EXISTS play_days (
  user_id integer NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  day     date NOT NULL,
  store   text NOT NULL,
  title   text NOT NULL,
  PRIMARY KEY (user_id, day, store, title)
);
ALTER TABLE users ADD COLUMN IF NOT EXISTS level_seen integer NOT NULL DEFAULT 0;
CREATE TABLE IF NOT EXISTS quest_log (
  user_id integer NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  day     date NOT NULL,
  quest   text NOT NULL,
  xp      integer NOT NULL,
  PRIMARY KEY (user_id, day, quest)
);
CREATE TABLE IF NOT EXISTS goals (
  id           integer GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  user_id      integer NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  store        text NOT NULL,
  title        text NOT NULL,
  deadline     date NOT NULL,
  completed_at timestamptz,
  UNIQUE (user_id, store, title)
);
-- O que aparece no mural e na retrospectiva.
CREATE TABLE IF NOT EXISTS events (
  id         integer GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  user_id    integer NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  type       text NOT NULL,
  store      text NOT NULL DEFAULT '',
  title      text NOT NULL DEFAULT '',
  amount     integer NOT NULL DEFAULT 0,
  day        date NOT NULL,
  created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS events_user ON events (user_id, id);
CREATE TABLE IF NOT EXISTS reactions (
  event_id integer NOT NULL REFERENCES events(id) ON DELETE CASCADE,
  user_id  integer NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  reaction text NOT NULL,
  PRIMARY KEY (event_id, user_id)
);
CREATE TABLE IF NOT EXISTS notifications (
  id         integer GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  user_id    integer NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  type       text NOT NULL,
  message    text NOT NULL,
  dedupe     text,
  read       boolean NOT NULL DEFAULT false,
  created_at timestamptz NOT NULL DEFAULT now(),
  UNIQUE (user_id, dedupe)
);
-- Login com Google/Apple (via Firebase) e aparelhos para push.
ALTER TABLE users ADD COLUMN IF NOT EXISTS firebase_uid text UNIQUE;
CREATE TABLE IF NOT EXISTS devices (
  token      text PRIMARY KEY,
  user_id    integer NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  platform   text NOT NULL,
  updated_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS devices_user ON devices (user_id);
-- Pontuação própria de cada loja (Gamerscore, troféus, pontos), em JSON.
ALTER TABLE connections ADD COLUMN IF NOT EXISTS score text NOT NULL DEFAULT '';
CREATE TABLE IF NOT EXISTS score_history (
  user_id integer NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  store   text NOT NULL,
  day     date NOT NULL,
  unit    text NOT NULL,
  value   integer NOT NULL,
  PRIMARY KEY (user_id, store, day)
);
-- Amigos de quem a pessoa não quer aviso de conquista.
CREATE TABLE IF NOT EXISTS friend_mutes (
  user_id   integer NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  friend_id integer NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  PRIMARY KEY (user_id, friend_id)
);
CREATE INDEX IF NOT EXISTS games_user_store ON games (user_id, store);
-- Marcações feitas à mão (curadoria) e sugeridas pela comunidade: conquistas perdíveis e de multiplayer.
-- game_key é o título normalizado, então vale em todas as lojas. Sugestão só aparece depois de PUBLISHED.
CREATE TABLE IF NOT EXISTS curated_flags (
  id              integer GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  game_key        text NOT NULL,
  game_title      text NOT NULL,
  kind            text NOT NULL,
  achievement     text NOT NULL,
  achievement_key text NOT NULL,
  note            text NOT NULL DEFAULT '',
  source          text NOT NULL DEFAULT '',
  status          text NOT NULL DEFAULT 'PENDING',
  suggested_by    integer REFERENCES users(id) ON DELETE SET NULL,
  created_at      timestamptz NOT NULL DEFAULT now(),
  UNIQUE (game_key, kind, achievement_key)
);
CREATE INDEX IF NOT EXISTS curated_flags_game ON curated_flags (game_key, status);
-- Primeira e última conquista de jogos 100%, para a mediana de tempo. Uma linha por pessoa e jogo.
CREATE TABLE IF NOT EXISTS completion_times (
  user_id  integer NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  game_key text NOT NULL,
  minutes  integer NOT NULL,
  PRIMARY KEY (user_id, game_key)
);
CREATE INDEX IF NOT EXISTS completion_times_game ON completion_times (game_key);
-- Diário por jogo. Privado por padrão; visibility fica pronto para uma fase futura.
CREATE TABLE IF NOT EXISTS reviews (
  user_id    integer NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  game_key   text NOT NULL,
  title      text NOT NULL,
  stars      integer NOT NULL CHECK (stars BETWEEN 0 AND 5),
  comment    text NOT NULL DEFAULT '',
  visibility text NOT NULL DEFAULT 'PRIVATE',
  updated_at timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (user_id, game_key)
);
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
