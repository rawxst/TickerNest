'use strict';

// Run with node --test work/feed44-tests/test.cjs. No network or API keys.
const test = require('node:test');
const assert = require('node:assert/strict');
const { readFileSync } = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const source = file => readFileSync(path.resolve(__dirname, file), 'utf8');
const market = require('../../outputs/stock-tracker/market-data.js');
const extras = Array.from({ length: 64 }, (_, i) => 'TEST' + i);
const csv = ['SYMBOL,COMPANY,SERIES', 'BAD SYMBOL,Test,EQ,', 'INFY,Duplicate,EQ,', 'OTHER,Other,BE,',
  ...extras.map(symbol => symbol + ',"Dummy, Ltd",EQ,')].join('\n');
const tick = () => new Promise(resolve => setImmediate(resolve));

function engine({ subscribed = false, storage = new Map(), clock = Date, provider, directory = () => csv } = {}) {
  const messages = { directory: [], quotes: [], history: [], previews: [] };
  const NativeEngine = { ready() {} };
  for (const [key, list] of Object.entries(messages)) {
    NativeEngine[key] = (generation, ticket, data) => list.push({ ticket, data: data && JSON.parse(data) });
  }
  const context = vm.createContext({
    NativeEngine, MarketData: { stocks: market.stocks, indices: market.indices },
    location: { origin: 'https://appassets.androidplatform.net', search: '?generation=4' },
    localStorage: { getItem: key => storage.get(key), setItem: (key, value) => storage.set(key, value) },
    Date: clock, URLSearchParams, Headers, AbortSignal, TextEncoder, btoa,
    FeedSettings: { usingSubscription: () => subscribed },
    module: {}, require: () => market,
    fetch: async (url, { headers }) => {
      if (url.endsWith('/directory')) return new Response(directory());
      if (url.endsWith('/gdf')) {
        const params = new URLSearchParams(headers['X-Tracker-Params']);
        return Response.json(await provider(headers['X-Tracker-Method'], Object.fromEntries(params), headers['X-Tracker-Params']));
      }
      const rpc = JSON.parse(atob(headers.get('X-Tracker-Body')));
      if (rpc.method === 'initialize') return Response.json({ id: rpc.id, result: { protocolVersion: rpc.params.protocolVersion } });
      if (rpc.method === 'notifications/initialized') return new Response();
      const structuredContent = await provider(rpc.params.name, rpc.params.arguments);
      return Response.json({ id: rpc.id, result: { structuredContent } });
    }
  });
  context.window = context;
  vm.runInContext(source('../../outputs/stock-tracker/public-feed.cjs'), context);
  context.createPublicFeed = context.module.exports.createPublicFeed;
  for (const file of ['gdf.js', 'android-feed.js', 'native-engine.js']) {
    vm.runInContext(source('../android-src/web/' + file), context);
  }
  return { ...context.TrackerEngine, messages };
}

test('directory coalesces reads and survives restarts without extending its deadline', async () => {
  const storage = new Map();
  let reads = 0, now = Date.now();
  const start = () => engine({ storage, clock: { now: () => now }, directory: () => { reads++; return csv; } });
  const app = start();
  await Promise.all([app.directory(1), app.directory(2)]);
  const entries = app.messages.directory[0].data;
  assert.equal(entries.length, market.stocks.length + market.indices.length + extras.length);
  assert.equal(entries.find(item => item.symbol === 'TEST0').name, 'Dummy, Ltd');
  now += 86_399_999;
  const restart = start();
  await restart.directory(3);
  assert.equal(reads, 1);
  now++;
  await restart.directory(4);
  assert.equal(reads, 2);
  storage.set([...storage.keys()][0], JSON.stringify({ time: now, csv: 'invalid' }));
  await start().directory(5);
  assert.equal(reads, 3);
});

test('subscription batches once per 25 unique stocks, sharing in-flight work across changed watchlists', async () => {
  const groups = [], indices = [];
  let now = Date.now();
  const app = engine({ subscribed: true, clock: { now: () => now }, provider: async (name, args, raw) => {
    await tick();
    const quote = { LastTradePrice: 100, Close: 90, LastTradeTime: now };
    if (name === 'GetLastQuoteArray') {
      const ids = raw.split('instrumentIdentifiers=')[1].split('+').map(decodeURIComponent);
      if (args.exchange === 'NSE') groups.push(ids);
      else indices.push([args.exchange, ids]);
      return ids.map(InstrumentIdentifier => ({ ...quote, InstrumentIdentifier, Exchange: args.exchange }));
    }
    return { MESSAGES: [] };
  } });
  await Promise.all([app.refresh(1, [...extras.slice(0, 50), 'TEST2', 'INFY']), app.refresh(2, extras.slice(0, 51))]);
  assert.deepEqual(groups.map(ids => ids.length), [25, 25, 10, 1]);
  assert.equal(new Set(groups.flat()).size, 61);
  assert.deepEqual(indices, [['NSE_IDX', ['NIFTY 50', 'NIFTY BANK']], ['BSE_IDX', ['SENSEX']]]);
  const snapshot = app.messages.quotes.find(row => row.ticket === 2).data;
  assert.equal(Object.keys(snapshot.quotes).length, 64);
  assert.equal(snapshot.quotes.TEST50.price, 100);
  assert.equal(snapshot.quotes.NIFTY.name, 'NIFTY 50');
  assert.equal(snapshot.quotes.BANKNIFTY.name, 'NIFTY BANK');
  assert.equal(snapshot.quotes.SENSEX.price, 100);
  await app.refresh(3, ['TEST0', 'INFY']);
  assert.equal(groups.length, 4);
  now += 4000;
  await app.refresh(4, ['TEST0']);
  assert.equal(groups.at(-1).length, 11);
});

test('subscription accepts wrapped results and rejects unknown identifiers and wrong-exchange rows', async () => {
  const app = engine({ subscribed: true, provider: async (name, args) => {
    const quote = (InstrumentIdentifier, Exchange) => ({ InstrumentIdentifier, Exchange, LastTradePrice: 100, LastTradeTime: Date.now() });
    if (name !== 'GetLastQuoteArray') return { MESSAGES: [] };
    if (args.exchange === 'NSE_IDX') return { Result: [
      quote('NIFTY BANK', 'NSE_IDX'), quote('NIFTY 50', 'BSE_IDX'), quote('NIFTY', 'NSE_IDX'), quote('UNKNOWN', 'NSE_IDX')
    ] };
    if (args.exchange === 'BSE_IDX') return [quote('SENSEX', 'NSE_IDX')];
    return [quote('INFY', 'BSE'), quote('ITC', 'NSE')];
  } });
  await app.refresh(1, []);
  const { quotes } = app.messages.quotes[0].data;
  assert.deepEqual(Object.keys(quotes).sort(), ['BANKNIFTY', 'ITC']);
});

test('overlapping public snapshots and chart request share calls, bound concurrency and tolerate one missing quote', async () => {
  let active = 0, peak = 0, indices = 0;
  const stocks = [];
  const app = engine({ provider: async (name, args) => {
    if (name === 'cm_get_live_indices') { indices++; return { indices: {} }; }
    if (name === 'cm_get_equity_stocks') throw new Error('Unavailable list endpoint');
    if (name !== 'cm_get_stock_quote') throw new Error('Unexpected tool');
    stocks.push(args.symbol);
    peak = Math.max(peak, ++active);
    await tick();
    active--;
    if (args.symbol === 'TEST4') throw new Error('Unavailable');
    return { stock: { symbol: args.symbol, lastTradedPrice: 100, latestTimestamp: '2026-01-12 10:00:00' } };
  } });
  await Promise.all([app.refresh(1, [...extras.slice(0, 33), 'INFY']), app.refresh(2, extras), app.history(3, 'TEST10', '1D')]);
  assert.equal(peak, 6);
  assert.equal(indices, 2);
  assert.equal(stocks.length, extras.length + market.stocks.length);
  assert.equal(stocks.length, new Set(stocks).size);
  const snapshot = app.messages.quotes.find(row => row.ticket === 2).data;
  assert.equal(snapshot.quotes.TEST63.price, 100);
  assert.equal(snapshot.quotes.TEST4, undefined);
  assert.equal(app.messages.history[0].data.points[0].price, 100);
});

test('public prefix batches include featured stocks and only uncached misses, validating rows before fallback', async () => {
  const groups = [], singles = [];
  const row = symbol => ({ symbol, series: 'EQ', lastTradedPrice: 100, latestTimestamp: '2026-01-12 10:00:00' });
  const app = engine({ provider: async (name, args) => {
    if (name === 'cm_get_live_indices') return { indices: {} };
    if (name === 'cm_get_equity_stocks') {
      groups.push([args.symbolFilter, args.limit]);
      if (args.symbolFilter === 'I') return { stocks: [row('INFY'), row('ICICIBANK'), row('ITC'), row('INVALID')] };
      return { stocks: [
        row('TMPV'), row('TCS'), row('TEST0'), { ...row('TEST1'), series: 'BE' },
        { ...row('TEST2'), latestTimestamp: null }, { ...row('TEST3'), lastTradedPrice: -1 }
      ] };
    }
    singles.push(args.symbol);
    return { stock: { ...row(args.symbol), lastTradedPrice: 105 } };
  } });
  await app.refresh(1, extras.slice(0, 5));
  assert.deepEqual(groups.sort(), [['I', 500], ['T', 500]]);
  assert.deepEqual(singles.sort(), ['BHARTIARTL', 'HDFCBANK', 'LT', 'RELIANCE', 'SBIN', 'TEST1', 'TEST2', 'TEST3', 'TEST4']);
  const snapshot = app.messages.quotes[0].data;
  assert.equal(snapshot.quotes.INVALID, undefined);
  assert.equal(snapshot.quotes.INFY.price, 100);
  assert.equal(snapshot.quotes.INFY.asOf, Date.parse('2026-01-12T10:00:00+05:30'));
  assert.equal(snapshot.quotes.TEST1.price, 105);
  await app.refresh(2, extras.slice(0, 6));
  assert.equal(groups.length, 2);
  assert.equal(singles.at(-1), 'TEST5');
});

test('previews skip action calls and share prices with detail ranges, including the first yearly page', async () => {
  let active = 0, peak = 0, actions = 0;
  const symbols = [];
  const app = engine({ provider: async (name, args) => {
    if (name === 'get_corporate_actions') { actions++; return { actions: [{ exDate: '2026-01-12' }] }; }
    if (name !== 'get_stock_history') throw new Error('Unexpected tool');
    symbols.push(args.symbol);
    peak = Math.max(peak, ++active);
    await tick();
    active--;
    if (args.symbol === 'TEST3') throw new Error('Unavailable');
    if (args.endDate !== 'today') return { data: [{ date: '2025-10-02', close: 90 }] };
    return { data: [{ date: '2026-01-12', close: 100 }, { date: '2026-01-13', close: 101 }], next_end_date: '2025-10-10' };
  } });
  await app.previews(1, ['TEST1', ...extras]);
  const previews = app.messages.previews[0].data;
  assert.equal(Object.keys(previews).length, 11);
  assert.equal(previews.TEST3, undefined);
  assert.equal(previews.TEST1.points.length, 2);
  assert.equal(peak, 3);
  assert.equal(symbols.length, 12);
  assert.equal(actions, 0);
  await Promise.all([app.history(2, 'TEST1', '1W'), app.history(3, 'TEST1', '1M')]);
  assert.equal(actions, 1);
  assert.equal(symbols.length, 12);
  assert.match(app.messages.history[0].data.notes.join(' '), /2026-01-12/);
  await app.history(4, 'TEST1', '1Y');
  assert.equal(symbols.length, 13);
  assert.equal(app.messages.history.at(-1).data.points.length, 3);
});

test('superseded previews drop queued requests and never replace newer results', async () => {
  const calls = [];
  const app = engine({ provider: async (name, args) => {
    calls.push(args.symbol);
    await tick();
    return { data: [{ date: '2026-01-12', close: 100 }, { date: '2026-01-13', close: 101 }] };
  } });
  const first = app.previews(1, extras);
  await tick();
  await Promise.all([first, app.previews(2, ['TEST63'])]);
  assert.equal(calls.length, 4);
  assert.deepEqual(app.messages.previews.map(row => row.ticket), [2]);
  assert.deepEqual(Object.keys(app.messages.previews[0].data), ['TEST63']);
});
