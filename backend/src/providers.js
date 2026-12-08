// Conexões reais com cada fonte. Todas são tratadas como frágeis: erro vira mensagem clara para o usuário.
// Nunca registrar em log as URLs ou os erros originais: eles podem carregar a chave do usuário.
import { exchangeAccessCodeForAuthTokens, exchangeNpssoForAccessCode, getUserTitles } from 'psn-api';

export class ProviderError extends Error {}

const game = (title, unlocked, total, platinum = total > 0 && unlocked >= total) => ({
  title: String(title).slice(0, 120),
  unlocked,
  total,
  platinum,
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
      games.push(game(item.Title ?? item.title, item.NumAwarded ?? item.numAwarded ?? 0, item.MaxPossible ?? item.maxPossible ?? 0));
    }
    if (offset + size >= (body.Total ?? body.total ?? 0)) break;
  }
  return games;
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
      return game(title.name, unlocked, total >= unlocked ? total : 0);
    });
}

const trophies = (counts = {}) => ['bronze', 'silver', 'gold', 'platinum'].reduce((sum, kind) => sum + (counts[kind] ?? 0), 0);

async function playStation({ credential }) {
  try {
    const code = await exchangeNpssoForAccessCode(credential);
    const auth = await exchangeAccessCodeForAuthTokens(code);
    const games = [];
    for (let offset = 0; offset < 4000; offset += 800) {
      const page = await getUserTitles(auth, 'me', { limit: 800, offset });
      if (!Array.isArray(page.trophyTitles)) throw new Error('resposta inesperada');
      for (const title of page.trophyTitles) {
        games.push(game(title.trophyTitleName, trophies(title.earnedTrophies), trophies(title.definedTrophies), (title.earnedTrophies?.platinum ?? 0) > 0));
      }
      if (offset + 800 >= page.totalItemCount) break;
    }
    return games;
  } catch {
    throw new ProviderError('A PlayStation não aceitou o token. Ele pode ter vencido: copie um npsso novo.');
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
});
