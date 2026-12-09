import { STORES } from './stores.js';

const RECENT_DAYS = 30;

/** Mesmo jogo escrito de jeitos diferentes ("Jogo™" e "jogo") cai no mesmo grupo. */
export const titleKey = (title) =>
  title.normalize('NFD').replace(/\p{M}|[™®©]/gu, '').toLowerCase().replace(/[^\p{L}\p{N}]+/gu, ' ').trim() || title;

/**
 * 100% vence tudo; depois vale o que a pessoa marcou; senão é estimado pela última atividade.
 * STARTED: tem conquistas, mas a fonte não diz quando.
 */
export function gameStatus({ unlocked, total, last_played: lastPlayed, mark }, now = Date.now()) {
  if (total > 0 && unlocked >= total) return 'COMPLETE';
  if (mark) return mark;
  if (lastPlayed) return now - new Date(lastPlayed).getTime() <= RECENT_DAYS * 86_400_000 ? 'PLAYING' : 'STOPPED';
  return unlocked > 0 ? 'STARTED' : 'NEVER';
}

export function groupLibrary(rows) {
  const groups = new Map();
  for (const row of rows) {
    const key = titleKey(row.title);
    if (!groups.has(key)) groups.set(key, { title: row.title, image: '', copies: [] });
    const group = groups.get(key);
    group.image ||= row.image;
    group.copies.push({
      id: row.id,
      store: row.store,
      unlocked: row.unlocked,
      total: row.total,
      image: row.image,
      status: gameStatus(row),
      marked: Boolean(row.mark),
    });
  }
  for (const group of groups.values()) group.copies.sort((a, b) => STORES.indexOf(a.store) - STORES.indexOf(b.store));
  return [...groups.values()];
}
