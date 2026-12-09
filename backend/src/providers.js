// Conexões reais com cada fonte. Todas são tratadas como frágeis: erro vira mensagem clara para o usuário.
// Nunca registrar em log as URLs ou os erros originais: eles podem carregar a chave do usuário.
import {
  exchangeAccessCodeForAuthTokens,
  exchangeNpssoForAccessCode,
  getTitleTrophies,
  getUserPlayedGames,
  getUserTitles,
  getUserTrophiesEarnedForTitle,
} from 'psn-api';

export class ProviderError extends Error {}

const RA_MEDIA = 'https://media.retroachievements.org';

/** Só aceita endereços https de imagem; o Xbox às vezes manda http. */
const picture = (url) => {
  const text = String(url ?? '').replace(/^http:/, 'https:');
  return text.startsWith('https://') ? text.slice(0, 500) : '';
};

/** Data em ISO, ou null. O RetroAchievements manda "2026-01-31 12:00:00" em UTC. */
const date = (value) => {
  if (!value) return null;
  const text = String(value);
  const parsed = new Date(/^\d{4}-\d\d-\d\d \d\d:\d\d:\d\d$/.test(text) ? `${text.replace(' ', 'T')}Z` : text);
  return Number.isNaN(parsed.getTime()) || parsed.getUTCFullYear() < 1990 ? null : parsed.toISOString();
};

const percent = (value) => {
  const number = Number(value);
  return Number.isFinite(number) && number >= 0 && number <= 100 ? Math.round(number * 10) / 10 : null;
};

const game = (title, unlocked, total, { platinum = total > 0 && unlocked >= total, externalId = '', service = '', image = '', lastPlayed = null } = {}) => ({
  title: String(title).slice(0, 120),
  unlocked,
  total,
  platinum,
  externalId: String(externalId ?? ''),
  service,
  image,
  lastPlayed,
});

const achievement = (name, description, unlocked, { unlockedAt = null, rarity = null, image = '' } = {}) => ({
  name: String(name ?? 'Conquista').slice(0, 200),
  description: String(description ?? '').slice(0, 500),
  unlocked,
  unlockedAt: unlocked ? unlockedAt : null,
  rarity,
  image,
});

async function getJson(fetch, url, headers, name) {
  let response;
  try {
    response = await fetch(url, { headers, signal: AbortSignal.timeout(20_000) });
  } catch {
    throw new ProviderError(`${name} não respondeu. Tente de novo mais tarde.`);
  }
  if (response.status === 429) throw new ProviderError(`Limite de requisições do ${name} atingido. Tente daqui a uma hora.`);
  if (response.status === 401 || response.status === 403) throw new ProviderError(`${name} recusou a chave. Confira e cole de novo.`);
  if (!response.ok) throw new ProviderError(`${name} respondeu com erro (${response.status}).`);
  try {
    return await response.json();
  } catch {
    throw new ProviderError(`${name} mandou uma resposta que o app não entende.`);
  }
}

async function retroAchievements({ credential, username }, { fetch }) {
  const games = [];
  const size = 500;
  for (let offset = 0; offset < 5000; offset += size) {
    const url = new URL('https://retroachievements.org/API/API_GetUserCompletionProgress.php');
    url.search = new URLSearchParams({ u: username, y: credential, c: size, o: offset });
    const body = await getJson(fetch, url, {}, 'RetroAchievements');
    const results = body.Results ?? body.results;
    if (!Array.isArray(results)) throw new ProviderError('RetroAchievements não aceitou o usuário ou a chave.');
    for (const item of results) {
      const icon = item.ImageIcon ?? item.imageIcon;
      games.push(game(item.Title ?? item.title, item.NumAwarded ?? item.numAwarded ?? 0, item.MaxPossible ?? item.maxPossible ?? 0, {
        externalId: item.GameID ?? item.gameId,
        image: icon ? picture(RA_MEDIA + icon) : '',
        lastPlayed: date(item.MostRecentAwardedDate ?? item.mostRecentAwardedDate),
      }));
    }
    if (offset + size >= (body.Total ?? body.total ?? 0)) break;
  }
  return games;
}

async function retroAchievementList({ credential, username }, { externalId }, { fetch }) {
  const url = new URL('https://retroachievements.org/API/API_GetGameInfoAndUserProgress.php');
  url.search = new URLSearchParams({ u: username, y: credential, g: externalId });
  const body = await getJson(fetch, url, {}, 'RetroAchievements');
  const list = body.Achievements ?? body.achievements;
  if (!list || typeof list !== 'object') throw new ProviderError('RetroAchievements não mandou as conquistas desse jogo.');
  const players = Number(body.NumDistinctPlayers ?? body.numDistinctPlayersCasual) || 0;
  return Object.values(list)
    .sort((a, b) => (a.DisplayOrder ?? a.displayOrder ?? 0) - (b.DisplayOrder ?? b.displayOrder ?? 0))
    .map((item) => {
      const earned = item.DateEarned ?? item.dateEarned ?? item.DateEarnedHardcore ?? item.dateEarnedHardcore;
      const badge = item.BadgeName ?? item.badgeName;
      const awarded = Number(item.NumAwarded ?? item.numAwarded) || 0;
      return achievement(item.Title ?? item.title, item.Description ?? item.description, Boolean(earned), {
        unlockedAt: date(earned),
        rarity: players ? percent((awarded * 100) / players) : null,
        image: badge ? picture(`${RA_MEDIA}/Badge/${encodeURIComponent(badge)}.png`) : '',
      });
    });
}

// O formato desta resposta não está na documentação do OpenXBL: confirmar com uma chave de verdade.
async function openXbl({ credential }, { fetch }) {
  const body = await getJson(fetch, 'https://api.xbl.io/v2/achievements', { 'x-authorization': credential, accept: 'application/json' }, 'OpenXBL');
  const titles = body.titles ?? body.content?.titles;
  if (!Array.isArray(titles)) throw new ProviderError('O OpenXBL mandou uma resposta que o app não entende.');
  return titles
    .filter((title) => title.achievement)
    .map((title) => {
      const unlocked = Number(title.achievement.currentAchievements) || 0;
      const total = Number(title.achievement.totalAchievements) || 0;
      // Alguns jogos vêm sem o total; nesse caso 0 = desconhecido.
      return game(title.name, unlocked, total >= unlocked ? total : 0, {
        externalId: title.titleId,
        image: picture(title.displayImage),
        lastPlayed: date(title.titleHistory?.lastTimePlayed),
      });
    });
}

// Também fora da documentação do OpenXBL: confirmar com uma chave de verdade.
async function openXblList({ credential }, { externalId }, { fetch }) {
  const url = `https://api.xbl.io/v2/achievements/title/${encodeURIComponent(externalId)}`;
  const body = await getJson(fetch, url, { 'x-authorization': credential, accept: 'application/json' }, 'OpenXBL');
  const list = body.achievements ?? body.content?.achievements;
  if (!Array.isArray(list)) throw new ProviderError('O OpenXBL não mandou as conquistas desse jogo.');
  return list.map((item) => {
    const unlocked = item.progressState === 'Achieved';
    return achievement(item.name, (unlocked ? item.description : item.lockedDescription) || item.description, unlocked, {
      unlockedAt: date(item.progression?.timeUnlocked),
      rarity: percent(item.rarity?.currentPercentage),
      image: picture(item.mediaAssets?.[0]?.url),
    });
  });
}

const trophies = (counts = {}) => ['bronze', 'silver', 'gold', 'platinum'].reduce((sum, kind) => sum + (counts[kind] ?? 0), 0);

const playStationAuth = async (npsso) => exchangeAccessCodeForAuthTokens(await exchangeNpssoForAccessCode(npsso));

/** "PT228H56M33S" em minutos. */
const minutes = (duration) => {
  const [, h = 0, m = 0] = /^PT(?:(\d+)H)?(?:(\d+)M)?/.exec(String(duration ?? '')) ?? [];
  return Number(h) * 60 + Number(m);
};

/** Tempo de jogo e última partida (PS4/PS5). É um extra: se falhar, os troféus continuam valendo. */
async function playStationPlayed(auth, games) {
  try {
    const { titles } = await getUserPlayedGames(auth, 'me', { limit: 200 });
    games.playMinutes = titles.reduce((sum, title) => sum + minutes(title.playDuration), 0);
    games.sessions = titles.map((title) => ({ title: title.name, lastPlayed: date(title.lastPlayedDateTime) }));
  } catch {
    // sem tempo de jogo desta vez
  }
}

async function playStation({ credential }) {
  try {
    const auth = await playStationAuth(credential);
    const games = [];
    for (let offset = 0; offset < 4000; offset += 800) {
      const page = await getUserTitles(auth, 'me', { limit: 800, offset });
      if (!Array.isArray(page.trophyTitles)) throw new Error('resposta inesperada');
      for (const title of page.trophyTitles) {
        games.push(game(title.trophyTitleName, trophies(title.earnedTrophies), trophies(title.definedTrophies), {
          platinum: (title.earnedTrophies?.platinum ?? 0) > 0,
          externalId: title.npCommunicationId,
          service: title.npServiceName,
          image: picture(title.trophyTitleIconUrl),
          lastPlayed: date(title.lastUpdatedDateTime),
        }));
      }
      if (offset + 800 >= page.totalItemCount) break;
    }
    await playStationPlayed(auth, games);
    return games;
  } catch {
    throw new ProviderError('A PlayStation não aceitou o token. Ele pode ter vencido: copie um npsso novo.');
  }
}

async function playStationList({ credential }, { externalId, service }) {
  try {
    const auth = await playStationAuth(credential);
    const options = { npServiceName: service || 'trophy2' };
    const [all, mine] = await Promise.all([
      getTitleTrophies(auth, externalId, 'all', options),
      getUserTrophiesEarnedForTitle(auth, 'me', externalId, 'all', options),
    ]);
    const earned = new Map(mine.trophies.map((item) => [item.trophyId, item]));
    return all.trophies.map((item) => {
      const own = earned.get(item.trophyId);
      return achievement(item.trophyName, item.trophyDetail, Boolean(own?.earned), {
        unlockedAt: date(own?.earnedDateTime),
        rarity: percent(own?.trophyEarnedRate),
        image: picture(item.trophyIconUrl),
      });
    });
  } catch {
    throw new ProviderError('Não consegui buscar os troféus. O token pode ter vencido: copie um npsso novo.');
  }
}

/** Lê o log.txt do TrophyNX (tem nomes e totais) ou, sem eles, o unlocks/<usuario>.json. */
export function parseTrophyNx(content) {
  const text = content.replace(/^﻿/, '');
  if (text.startsWith('TrophyNX scan log')) {
    const headers = [...text.matchAll(/^== (.+) \[(\d+)\/(\d+)\]\r?$/gm)];
    // O primeiro bloco é o resumo geral do TrophyNX, não um jogo.
    return headers.slice(1)
      .map(([, name, unlocked, total]) => game(name, Number(unlocked), Number(total)))
      .filter((item) => item.total > 0);
  }
  let data;
  try {
    data = JSON.parse(text);
  } catch {
    data = null;
  }
  const keys = data && !Array.isArray(data) ? Object.keys(data).filter((key) => /^[0-9A-F]{16}\/.+/.test(key)) : [];
  if (!keys.length) throw new ProviderError('Não reconheci o arquivo. Envie o log.txt ou o unlocks/<usuario>.json do TrophyNX.');
  const counts = new Map();
  for (const key of keys) counts.set(key.slice(0, 16), (counts.get(key.slice(0, 16)) ?? 0) + 1);
  return [...counts].map(([titleId, unlocked]) => game(`Jogo ${titleId}`, unlocked, 0));
}

export const createProviders = ({ fetch = globalThis.fetch } = {}) => ({
  RETROARCH: (account) => retroAchievements(account, { fetch }),
  XBOX: (account) => openXbl(account, { fetch }),
  PLAYSTATION: (account) => playStation(account),
  achievements: {
    RETROARCH: (account, item) => retroAchievementList(account, item, { fetch }),
    XBOX: (account, item) => openXblList(account, item, { fetch }),
    PLAYSTATION: (account, item) => playStationList(account, item),
  },
});
