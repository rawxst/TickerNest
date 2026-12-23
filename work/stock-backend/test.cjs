'use strict';

const test = require('node:test');
const assert = require('node:assert/strict');
const { once } = require('node:events');
const { createServer } = require('./server.cjs');
const { makeCache } = require('./market.cjs');
const fs = require('node:fs/promises');
const path = require('node:path');

// All market data below is synthetic. Only the ephemeral loopback server is contacted.
const config = { GDF_BASE_URL: 'https://provider.example/data', GDF_KEY: 'fixture+only=key' };
const now = Math.floor(Date.now() / 1000);
const names = ['M&M', ...Array.from({length: 26}, (_, n) => 'COMPANY' + n)];

function vendor(url) {
  const q = url.searchParams;
  switch (url.pathname) {
    case '/data/GetInstruments/':
      return { INSTRUMENTS: [...names, 'INFY'].map(id => ({
        Identifier: id, Description: 'Example ' + id, Series: 'EQ', '52WeekHigh': '330', '52WeekLow': 120
      })) };
    case '/data/GetLastQuoteArray/': {
      const ids = /instrumentIdentifiers=([^&]+)/.exec(url.search)[1].split('+').map(decodeURIComponent);
      const index = q.get('exchange').endsWith('_IDX');
      return ids.map(id => ({
        InstrumentIdentifier: id, Exchange: q.get('exchange'),
        LastTradePrice: index ? 4400 : '165', CLOSE: index ? 4500 : 150, LastTradeTime: now,
        TotalQtyTraded: 1201, hidden: 'never-publish'
      }));
    }
    case '/data/GetMarketMessages/':
      return { Messages: [{ ServerTime: now, MarketType: 'Normal Market Closed' }] };
    case '/data/GetHistory/':
      return { OHLC: [
        { LastTradeTime: now, Close: 170 },
        { LastTradeTime: now - 86400, Close: 140 },
        { LastTradeTime: now, Close: 165, High: 198, Low: 90, Open: 154, TradedQty: '4301' },
        { LastTradeTime: now, Close: 0 }, { LastTradeTime: now + 86400, Close: 3 }
      ] };
    default: throw new Error('Unknown request');
  }
}

async function fixture(t, env = config, respond = vendor) {
  const calls = [];
  const app = createServer(env, async (url, options) => {
    calls.push(url);
    assert.equal(options.redirect, 'error');
    assert.equal(url.origin, 'https://provider.example');
    assert.equal(url.searchParams.get('accessKey'), config.GDF_KEY);
    const result = await respond(url, options);
    return result instanceof Response ? result : Response.json(result);
  });
  app.listen(0, '127.0.0.1');
  await once(app, 'listening');
  t.after(() => new Promise(resolve => app.close(resolve)));
  const base = 'http://127.0.0.1:' + app.address().port;
  async function get(route, status = 200, options) {
    const result = await fetch(base + route, options);
    const data = await result.text();
    assert.equal(result.status, status, data.slice(0, 120));
    assert.equal(result.headers.get('cache-control'), 'no-store');
    assert.doesNotMatch(data, /fixture|never-publish|provider\.example/);
    return JSON.parse(data);
  }
  return { get, calls, base };
}

test('Unconfigured service has a health check and cannot serve made-up prices', async t => {
  const { get, calls } = await fixture(t, {});
  assert.deepEqual(await get('/healthz'), { ok: true, marketConfigured: false });
  assert.deepEqual(await get('/readyz', 503), { ok: false, marketConfigured: false, error: 'market_unconfigured' });
  await get('/v1/quotes', 503);
  await get('/v1/history?symbol=INFY&range=1M', 503);
  await get('/v1/previews?symbols=INFY', 503);
  await get('/v1/directory', 503);
  assert.deepEqual(await get('/v1/news'), []);
  assert.deepEqual(await get('/v1/events'), []);
  assert.equal(calls.length, 0);
});

test('Readiness shares directory and equity work, reports failures and recovers without restart', async t => {
  let clock = now * 1000;
  t.mock.method(Date, 'now', () => clock);
  let unavailable = false;
  const { get, calls } = await fixture(t, config, url => {
    if (unavailable) return new Response(config.GDF_KEY, { status: 401 });
    return vendor(url);
  });
  assert.deepEqual(await get('/healthz'), { ok: true, marketConfigured: true });
  await get('/readyz?symbol=INFY', 400);
  assert.equal(calls.length, 0);
  const [a, b] = await Promise.all([get('/readyz'), get('/readyz')]);
  assert.deepEqual(a, { ok: true, marketConfigured: true, checkedAt: clock });
  assert.deepEqual(a,b);
  assert.equal(calls.length, 2);
  assert.equal((await get('/v1/quotes?symbols=INFY')).quotes.INFY.price, 165);
  assert.equal(calls.length, 3); // Only the optional market status was missing.
  clock += 29999;
  assert.deepEqual(await get('/readyz'), a);
  unavailable = true;
  clock++;
  const failed = await get('/readyz', 503);
  assert.deepEqual(failed, { ok: false, marketConfigured: true, error: 'provider_unavailable' });
  assert.deepEqual(await get('/readyz', 503), failed);
  assert.equal(calls.length, 4);
  unavailable = false;
  clock += 3000;
  assert.equal((await get('/readyz')).checkedAt, clock);
  assert.equal(calls.length, 5);
});

test('Invalid provider inventory cannot mark the directory ready or masquerade as an unknown ticker', async t => {
  const { get } = await fixture(t, config, url =>
    url.pathname.endsWith('/GetInstruments/') ? { Instruments: [{ Series: 'BE', Identifier: 'INFY' }] } : vendor(url));
  const failure = await get('/readyz', 503);
  assert.equal(failure.error, 'directory_unavailable');
  await get('/v1/directory', 502);
  await get('/v1/history?symbol=COMPANY1&range=1M', 502);
  assert.equal((await get('/v1/quotes?symbols=INFY')).quotes.INFY.price, 165);
});

test('Provider URL validation rejects insecure connections, credentials and queries', () => {
  for (const url of ['http://a.example/', 'https://secret@a.example', 'https://a.example?bad', 'x']) {
    assert.throws(() => createServer({ ...config, GDF_BASE_URL: url }));
  }
  assert.throws(() => createServer({ GDF_KEY: 'fixture' }));
  for (const [key, value] of [['PROVIDER_TIMEOUT_MS',6501],['PREVIEW_TIMEOUT_MS',13001],
                              ['PROVIDER_TIMEOUT_MS','0'],['PREVIEW_TIMEOUT_MS','abc']]) {
    assert.throws(() => createServer({ ...config, [key]: value }));
  }
});

test('Cache pressure never evicts active requests or exceeds the bounded number of keys', async () => {
  const cache = makeCache(2);
  const pending = Promise.withResolvers();
  const a = cache('a',5000,() => pending.promise);
  const b = cache('b',5000,() => 2);
  await assert.rejects(cache('c',5000,() => 3), {status:503, message:'provider_busy'});
  assert.equal(await b, 2);
  assert.equal(await cache('c',5000,() => 3), 3);
  assert.equal(cache('a',5000,() => 5), a);
  pending.resolve(4);
  assert.equal(await a, 4);
});

test('Quotes and directory use documented vendor fields and coalesce concurrent requests', async t => {
  const { get, calls } = await fixture(t);
  const [a, b] = await Promise.all([
    get('/v1/quotes?symbols=INFY,M%26M,SENSEX,INFY'),
    get('/v1/quotes?symbols=SENSEX,M%26M,INFY')
  ]);
  assert.deepEqual(a,b);
  assert.equal(a.status, 'closed');
  assert.equal(a.quotes.INFY.price, 165);
  assert.equal(a.quotes.INFY.changePercent, 10);
  assert.equal(a.quotes.INFY.asOf, now * 1000);
  assert.equal(a.quotes['M&M'].name, 'Example M&M');
  assert.equal(a.quotes.INFY.fiftyTwoWeekHigh, 330);
  assert.equal(a.quotes.SENSEX.change, -100);
  assert.equal(a.feedType, 'gdf');
  assert.equal(a.mode, 'live');
  assert.equal(calls.length, 4);
  assert.ok(calls.some(url => url.searchParams.get('exchange') === 'BSE_IDX'));
  const stocks = await get('/v1/directory');
  assert.equal(stocks.find(stock => stock.symbol === 'INFY').name, 'Infosys');
  assert.equal(calls.length, 4);
});

test('Overlapping snapshots reuse each ticker and batch indices per exchange', async t => {
  const { get, calls } = await fixture(t, { ...config, GDF_INDICES: 'NIFTY,BANKNIFTY,NIFTYIT,SENSEX' });
  const quotes = await get('/v1/quotes?symbols=INFY,M%26M,NIFTY,BANKNIFTY,NIFTYIT,SENSEX');
  assert.deepEqual(quotes.missingSymbols, []);
  assert.equal(quotes.quotes.NIFTY.volume, null);
  const next = await get('/v1/quotes?symbols=BANKNIFTY,M%26M,TCS');
  assert.deepEqual(Object.keys(next.quotes).sort(), ['BANKNIFTY', 'M&M', 'TCS']);
  const arrays = calls.filter(url => url.pathname.endsWith('/GetLastQuoteArray/'));
  assert.equal(arrays.length, 4);
  assert.match(arrays.find(url => url.searchParams.get('exchange') === 'NSE_IDX').search,
    /instrumentIdentifiers=NIFTY%2050\+NIFTY%20BANK\+NIFTY%20IT/);
  assert.equal(arrays.at(-1).searchParams.get('instrumentIdentifiers'), 'TCS');
});

test('Separate servers isolate prices and directory data, expired prices never survive an outage', async t => {
  let clock = now * 1000;
  t.mock.method(Date, 'now', () => clock);
  let price = 123, high = 456;
  const first = await fixture(t, config, url => {
    const result = vendor(url);
    if (result.INSTRUMENTS) result.INSTRUMENTS.at(-1)['52WeekHigh'] = high;
    if (url.pathname.endsWith('/GetLastQuoteArray/')) {
      if (price === null) return new Response('', { status: 500 });
      result[0].LastTradePrice = price;
    }
    return result;
  });
  const second = await fixture(t);
  const path = '/v1/quotes?symbols=INFY';
  assert.equal((await first.get(path)).quotes.INFY.price, 123);
  assert.equal((await second.get(path)).quotes.INFY.price, 165);
  const readHigh = async server => (await server.get('/v1/directory'))
    .find(row => row.symbol === 'INFY').fiftyTwoWeekHigh;
  assert.equal(await readHigh(first), 456);
  assert.equal(await readHigh(second), 330);
  price = null;
  high = 567;
  clock += 4499;
  assert.equal((await first.get(path)).quotes.INFY.price, 123);
  clock++;
  await first.get(path, 502);
  assert.equal(await readHigh(first), 456);
  clock += 6 * 3600000;
  assert.equal(await readHigh(first), 567);
});

test('Splits into 25-symbol batches, respects index settings and flags partial results', async t => {
  const { get, calls } = await fixture(t, { ...config, GDF_INDICES: 'NIFTY' });
  const snapshot = await get('/v1/quotes?symbols=' + encodeURIComponent([...names, 'SENSEX'].join(',')));
  assert.equal(Object.keys(snapshot.quotes).length, names.length);
  assert.deepEqual(snapshot.missingSymbols, ['SENSEX']);
  const groups = calls.filter(url => url.pathname.endsWith('/GetLastQuoteArray/'));
  assert.deepEqual(groups.map(url => url.searchParams.get('instrumentIdentifiers').split(' ').length), [25, 2]);
  await get('/v1/history?symbol=SENSEX&range=1M', 404);
  assert.equal(Object.keys((await get('/v1/quotes')).quotes).length, 11);
});

test('Series are chronological with unique times, authentic candles and session-only 1D', async t => {
  const { get, calls } = await fixture(t);
  for (const period of ['1D', '1W', '1M', '3M', '1Y']) {
    const h = await get('/v1/history?symbol=NIFTY&range=' + period);
    assert.equal(h.points.length, period === '1D' ? 1 : 2);
    assert.deepEqual(h.points.at(-1), { time: now * 1000, price: 165, close: 165,
      high: 198, low: 90, open: 154, volume: 4301 });
  }
  assert.equal(calls.at(-1).searchParams.get('instrumentIdentifier'), 'NIFTY 50');
  assert.match(calls.at(-1).search, /NIFTY%2050/);
  assert.equal(calls.at(-1).searchParams.get('periodicity'), 'WEEK');
  await get('/v1/history?symbol=NIFTY&range=1Y');
  assert.equal(calls.length, 6);
});

test('One app request returns 12 previews, bounds upstream concurrency and shares detail history', async t => {
  let active = 0, peak = 0;
  const { get, calls } = await fixture(t, { ...config, CLIENT_REQUESTS_PER_MINUTE: 3 }, async url => {
    if (url.pathname.endsWith('/GetHistory/')) {
      peak = Math.max(peak, ++active);
      await new Promise(resolve => setImmediate(resolve));
      active--;
    }
    return vendor(url);
  });
  const ids = [...names.slice(0, 11), 'INFY'];
  const previews = await get('/v1/previews?symbols=' + encodeURIComponent([...ids, 'INFY'].join(',')));
  assert.deepEqual(Object.keys(previews).sort(), [...ids].sort());
  assert.equal(peak, 4);
  for (const id of ids) {
    assert.equal(previews[id].symbol, id);
    assert.equal(previews[id].range, '1M');
    assert.equal(previews[id].points.length, 2);
  }
  assert.deepEqual(await get('/v1/history?symbol=INFY&range=1M'), previews.INFY);
  assert.deepEqual(await get('/v1/previews?symbols=INFY,M%26M'), { INFY: previews.INFY, 'M&M': previews['M&M'] });
  assert.equal(calls.length, 13); // One directory lookup and one call per distinct uncached history.
  await get('/v1/previews?symbols=INFY', 429);
});

test('Previews validate inputs, omit unavailable entries and cache concurrent detail work', async t => {
  const { get, calls } = await fixture(t, config, url => {
    if (url.searchParams.get('instrumentIdentifier') === 'ITC') return new Response('', { status: 503 });
    return vendor(url);
  });
  for (const query of ['', '?symbols=', '?symbols=bad', '?symbols=ITC&range=1M', '?symbols=ITC&symbols=TCS',
    '?symbols=' + encodeURIComponent(names.slice(0, 13).join(','))]) {
    await get('/v1/previews' + query, 400);
  }
  assert.equal(calls.length, 0);
  const [previews, detail] = await Promise.all([
    get('/v1/previews?symbols=INFY,ITC,UNKNOWN'), get('/v1/history?symbol=INFY&range=1M')
  ]);
  assert.deepEqual(previews, { INFY: detail });
  await get('/v1/previews?symbols=ITC', 502);
  await get('/v1/previews?symbols=UNKNOWN', 404);
  assert.equal(calls.length, 3);
});

test('Whole-batch deadline keeps completed previews and stops dispatch while an in-flight detail finishes', async t => {
  const held = Promise.withResolvers();
  t.after(() => held.resolve());
  const { get, calls } = await fixture(t, { ...config, PREVIEW_TIMEOUT_MS: '200' }, async url => {
    if (url.pathname.endsWith('/GetHistory/') && url.searchParams.get('instrumentIdentifier') !== 'INFY') {
      await held.promise;
    }
    return vendor(url);
  });
  const data = await get('/v1/previews?symbols=INFY,ITC,TCS,LT,RELIANCE,SBIN,BHARTIARTL');
  assert.deepEqual(Object.keys(data), ['INFY']);
  const detail = get('/v1/history?symbol=ITC&range=1M');
  held.resolve();
  assert.equal((await detail).points.length, 2);
  assert.equal(calls.filter(url => url.pathname.endsWith('/GetHistory/')).length, 5);
});

test('Saturated preview workers leave room for an ordinary quote and a detail chart', async t => {
  const held = Promise.withResolvers();
  const started = Promise.withResolvers();
  let running = 0;
  const { get } = await fixture(t, config, async url => {
    if (url.pathname.endsWith('/GetHistory/') && url.searchParams.get('instrumentIdentifier') !== 'RELIANCE') {
      if (++running === 8) started.resolve();
      await held.promise;
    }
    return vendor(url);
  });
  const groups = [get('/v1/previews?symbols=TCS,ITC,INFY,LT'), get('/v1/previews?symbols=SBIN,TMPV,HDFCBANK,ICICIBANK')];
  const timer = setTimeout(() => started.reject(new Error('Preview groups did not start.')), 3000);
  try {
    await started.promise;
    await get('/v1/previews?symbols=RELIANCE',503);
    await get('/v1/quotes?symbols=RELIANCE');
    await get('/v1/history?symbol=RELIANCE&range=1M');
    assert.equal(running,8);
  } finally {
    clearTimeout(timer);
    held.resolve();
    await Promise.all(groups);
  }
});

test('Empty and one-point series cannot occupy a mini chart, oversized provider histories are trimmed', async t => {
  const { get } = await fixture(t, config, url => {
    if (!url.pathname.endsWith('/GetHistory/')) return vendor(url);
    const id = url.searchParams.get('instrumentIdentifier');
    const count = id === 'TCS' ? 0 : id === 'ITC' ? 1 : 90;
    return {OHLC: Array.from({length:count}, (_, i) => ({LastTradeTime:now-i*86400,Close:100+i}))};
  });
  await get('/v1/previews?symbols=ITC,TCS', 502);
  const data = await get('/v1/previews?symbols=INFY,ITC,TCS');
  assert.deepEqual(Object.keys(data), ['INFY']);
  assert.equal(data.INFY.points.length, 22);
  assert.equal(data.INFY.points.at(-1).price, 100);
});

test('Provider timeouts return safe errors and retry guidance, preserving other supported quotes', async t => {
  const { get } = await fixture(t, { ...config, PROVIDER_TIMEOUT_MS: '80' }, async (url, {signal}) => {
    if (url.searchParams.get('exchange') === 'BSE_IDX') {
      await new Promise((_, reject) => signal.addEventListener('abort', () => reject(new Error(url.href)), {once:true}));
    }
    return vendor(url);
  });
  const data = await get('/v1/quotes?symbols=SENSEX,INFY');
  assert.deepEqual(data.missingSymbols, ['SENSEX']);
  assert.equal(data.quotes.INFY.price, 165);
  assert.deepEqual(await get('/v1/quotes?symbols=SENSEX',504),{error:'provider_timeout'});
});

test('Client and provider retry guidance counts down to the next request window', async t => {
  let clock = now * 1000;
  t.mock.method(Date, 'now', () => clock);
  const { get,base } = await fixture(t,{...config,CLIENT_REQUESTS_PER_MINUTE:'2',PROVIDER_CALLS_PER_MINUTE:'1'});
  await get('/v1/directory');
  clock += 47750;
  const first = await fetch(base + '/v1/quotes?symbols=INFY');
  assert.equal(first.status,503);
  assert.equal(first.headers.get('retry-after'),'13');
  assert.deepEqual(await first.json(),{error:'provider_busy'});
  const next = await fetch(base + '/v1/directory');
  assert.equal(next.status,429);
  assert.equal(next.headers.get('retry-after'),'13');
  assert.deepEqual(await next.json(),{error:'rate_limited'});
  clock += 12250;
  await get('/v1/quotes?symbols=INFY');
});

test('Bad inputs cannot select an arbitrary endpoint or leak vendor credentials', async t => {
  const { get, calls } = await fixture(t, config, () => new Response('fixture secret', {status: 401}));
  for (const path of ['quotes?symbols=../secret', 'quotes?symbols=', 'quotes?symbols=A&symbols=B',
    'quotes?accessKey=x', 'history?symbol=INFY&range=2D', 'history?range=1D', 'news?symbol=bad',
    'quotes?symbols=' + Array(101).fill('A').join(',')]) {
    await get('/v1/' + path, 400);
  }
  await get('/v1/quotes', 405, {method:'POST'});
  await get('/v1/unknown', 404);
  assert.equal(calls.length, 0);
  await get('/v1/quotes', 502);
  await get('/v1/history?symbol=INFY&range=1M', 502);
});

test('Limits are enforced before provider requests and untrusted proxy headers are ignored', async t => {
  const { get, calls } = await fixture(t, { ...config, CLIENT_REQUESTS_PER_MINUTE: '2', PROVIDER_CALLS_PER_MINUTE: '1' });
  await get('/v1/directory');
  await get('/v1/history?symbol=INFY&range=1M', 503);
  await get('/v1/quotes', 429, { headers: { 'X-Real-IP': '192.0.2.1' } });
  assert.equal(calls.length, 1);
});

test('A limited provider budget prioritizes the requested quote over market status', async t => {
  const { get, calls } = await fixture(t, { ...config, PROVIDER_CALLS_PER_MINUTE: '2' });
  const data = await get('/v1/quotes?symbols=INFY');
  assert.equal(data.quotes.INFY.price, 165);
  assert.equal(data.status, 'unknown');
  assert.equal(calls.length, 2);
});

test('News and events support ticker filters, chronological sorting and safe links', async t => {
  const file = path.join(__dirname, '.test-content-' + process.pid + '.json');
  const article = { symbol: 'INFY', title: 'Fixture title', source: 'Example',
    url: 'https://news.example/story', time: (now - 86400) * 1000 };
  await fs.writeFile(file, JSON.stringify([article, { ...article, symbol: 'TCS', time: article.time + 3000 },
    { ...article, url: 'javascript:void(0)' }, { ...article, time: (now + 86400) * 1000 }
  ]), {flag:'wx'});
  t.after(() => fs.unlink(file));
  const { get } = await fixture(t, { NEWS_FILE: file, EVENTS_FILE: file });
  assert.deepEqual(await get('/v1/news?symbol=INFY'), [article]);
  assert.equal((await get('/v1/news'))[0].symbol, 'TCS');
  assert.equal((await get('/v1/events')).length, 1);
  assert.deepEqual(await get('/v1/events?symbol=TCS'), []);
});

test('Indexed time windows respect publication, IST midnight, the 100-row limit and cache refresh', async t => {
  const midnight = Date.UTC(2026, 1, 1, 18, 30);
  let clock = midnight - 1000;
  t.mock.method(Date, 'now', () => clock);
  const file = path.join(__dirname, '.test-index-' + process.pid + '.json');
  const rows = Array.from({ length: 220 }, (_, n) => ({
    symbol: 'INFY', title: 'Story ' + n, source: 'Example', url: 'https://example.org/',
    time: midnight + (n - 110) * 1000
  }));
  await fs.writeFile(file, JSON.stringify(rows), { flag: 'wx' });
  t.after(() => fs.unlink(file));
  const { get } = await fixture(t, { NEWS_FILE: file, EVENTS_FILE: file });
  assert.deepEqual(await get('/v1/news?symbol=INFY'), rows.slice(10, 110).reverse());
  assert.deepEqual(await get('/v1/events'), rows.slice(0, 100));
  await fs.writeFile(file, '[]');
  clock = midnight;
  assert.deepEqual(await get('/v1/news'), rows.slice(11, 111).reverse());
  assert.deepEqual(await get('/v1/events?symbol=INFY'), rows.slice(110, 210));
  clock += 60000;
  assert.deepEqual(await get('/v1/news'), []);
  assert.deepEqual(await get('/v1/events'), []);
});
