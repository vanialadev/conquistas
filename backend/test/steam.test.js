import assert from 'node:assert/strict';
import test from 'node:test';
import { createProviders, ProviderError } from '../src/providers.js';

const json = (body, status = 200) => ({ ok: status < 400, status, json: async () => body });
const fakeFetch = async (url) => {
  const { pathname, searchParams } = new URL(url);
  if (pathname.includes('ResolveVanityURL')) {
    return json({ response: searchParams.get('vanityurl') === 'ana' ? { success: 1, steamid: '76561198000000001' } : { success: 42 } });
  }
  if (pathname.includes('GetOwnedGames')) {
    return json({ response: { games: [
      { appid: 10, name: 'Com conquistas', playtime_forever: 90, rtime_last_played: 1_800_000_000 },
      { appid: 20, name: 'Sem conquistas', playtime_forever: 30, rtime_last_played: 1_700_000_000 },
      { appid: 30, name: 'Nunca jogado', playtime_forever: 0 },
    ] } });
  }
  if (pathname.includes('GetPlayerAchievements')) {
    if (searchParams.get('appid') === '20') return json({}, 400);
    return json({ playerstats: { achievements: [
      { apiname: 'A', achieved: 1, unlocktime: 1_790_000_000, name: 'Primeira', description: 'Comece' },
      { apiname: 'B', achieved: 0, unlocktime: 0, name: 'Segunda', description: '' },
    ] } });
  }
  if (pathname.includes('GetSchemaForGame')) {
    return json({ game: { availableGameStats: { achievements: [{ name: 'A', icon: 'https://x.test/a.jpg', icongray: 'https://x.test/ag.jpg' }] } } });
  }
  if (pathname.includes('GetGlobalAchievementPercentages')) {
    return json({ achievementpercentages: { achievements: [{ name: 'A', percent: '3.4' }, { name: 'B', percent: 50 }] } });
  }
  return json({}, 404);
};

test('Steam: jogos com conquistas, link do perfil e lista com raridade', async () => {
  const steam = createProviders({ fetch: fakeFetch, steamKey: 'chave' });
  const games = await steam.STEAM({ credential: 'https://steamcommunity.com/id/ana/' });
  assert.deepEqual(games.map((item) => [item.title, item.unlocked, item.total]), [['Com conquistas', 1, 2]]);
  assert.equal((await steam.STEAM({ credential: '76561198000000001' })).length, 1);
  const list = await steam.achievements.STEAM({ credential: 'ana' }, { externalId: '10' });
  assert.deepEqual(list.map((item) => [item.name, item.unlocked, item.rarity]), [['Primeira', true, 3.4], ['Segunda', false, 50]]);
  assert.equal(list[0].image, 'https://x.test/a.jpg');
});

test('Steam: perfil inexistente, sem chave no servidor e perfil privado', async () => {
  const steam = createProviders({ fetch: fakeFetch, steamKey: 'chave' });
  await assert.rejects(steam.STEAM({ credential: 'ninguem' }), /Não achei esse perfil/);
  await assert.rejects(steam.STEAM({ credential: '!!' }), ProviderError);
  await assert.rejects(createProviders({ fetch: fakeFetch }).STEAM({ credential: 'ana' }), /ainda não está ativa/);
  const closed = createProviders({ fetch: async () => json({ response: {} }), steamKey: 'chave' });
  await assert.rejects(closed.STEAM({ credential: '76561198000000001' }), /públicos/);
});
