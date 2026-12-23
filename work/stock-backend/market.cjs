'use strict';

const { setImmediate: nextTurn } = require('node:timers/promises');

// Public endpoints consume only the licensed vendor adapter, never the prototype NSE MCP feed.
const instruments = [
  ['RELIANCE', 'Reliance Industries', 'Energy'],
  ['TMPV', 'Tata Motors Passenger Vehicles', 'Automotive'],
  ['INFY', 'Infosys', 'Technology'],
  ['HDFCBANK', 'HDFC Bank', 'Financials'],
  ['TCS', 'Tata Consultancy Services', 'Technology'],
  ['ICICIBANK', 'ICICI Bank', 'Financials'],
  ['SBIN', 'State Bank of India', 'Financials'],
  ['BHARTIARTL', 'Bharti Airtel', 'Telecom'],
  ['ITC', 'ITC', 'Consumer goods'],
  ['LT', 'Larsen & Toubro', 'Industrials']
].map(([symbol, name, sector]) => ({ symbol, name, sector, exchange: 'NSE', isIndex: false }));

const indices = [
  ['NIFTY', 'NIFTY 50', 'NSE'], ['SENSEX', 'SENSEX', 'BSE'],
  ['BANKNIFTY', 'NIFTY BANK', 'NSE'], ['NIFTYIT', 'NIFTY IT', 'NSE']
].map(([symbol, name, exchange]) => ({ symbol, name, exchange, sector: 'Index', isIndex: true }));
const indexSymbols = new Set(indices.map(item => item.symbol));

const ranges = new Map([
  ['1D', { periodicity: 'MINUTE', period: 5, max: 80 }],
  ['1W', { periodicity: 'DAY', period: 1, max: 5 }],
  ['1M', { periodicity: 'DAY', period: 1, max: 22 }],
  ['3M', { periodicity: 'DAY', period: 1, max: 65 }],
  ['1Y', { periodicity: 'WEEK', period: 1, max: 52 }]
]);
const symbolPattern = /^[A-Z0-9][A-Z0-9&.-]{0,19}$/;
const indiaDay = new Intl.DateTimeFormat('en-CA', { timeZone: 'Asia/Kolkata', dateStyle: 'short' });
const feed = { mode: 'live', feedType: 'gdf', provider: 'Global Datafeeds' };

class ApiError extends Error {
  constructor(status, code, retryAfter) {
    super(code);
    this.status = status;
    this.retryAfter = retryAfter;
  }
}

function fields(row) {
  return Object.fromEntries(Object.entries(row ?? {}).map(([key, value]) => [key.toUpperCase(), value]));
}
function number(input) {
  if (typeof input !== 'number' && (typeof input !== 'string' || !input.trim())) return null;
  return Number.isFinite(+input) ? +input : null;
}
function price(input) { return number(input) > 0 ? +input : null; }
function timestamp(input) {
  const n = price(input);
  if (!n) return null;
  const ms = n < 1e12 ? n * 1000 : n;
  return Number.isSafeInteger(ms) && ms <= Date.now() + 60000 ? ms : null;
}
function text(input, max) {
  return typeof input === 'string' && input.length <= max && !/[\x00-\x1f]/.test(input)
    ? input.trim() : '';
}

// Share in-flight requests as well as completed values. A failed provider call never
// becomes a successful stale quote and should not cause an immediate retry storm.
function makeCache(limit) {
  const entries = new Map();
  return function cached(key, milliseconds, load) {
    const old = entries.get(key);
    if (old) entries.delete(key);
    if (old && old.until > Date.now()) {
      entries.set(key, old);
      return old.promise;
    }
    if (entries.size >= limit) {
      // Keep active promises shareable, even when the completed cache is full.
      for (const [id, item] of entries) {
        if (item.until !== Infinity) { entries.delete(id); break; }
      }
      if (entries.size >= limit) return Promise.reject(new ApiError(503, 'provider_busy', 3));
    }
    const entry = { until: Infinity };
    entry.promise = Promise.resolve().then(load).then(value => {
      entry.until = Date.now() + milliseconds;
      return value;
    }, error => {
      // A local capacity rejection never reached the provider. A user opening
      // the same symbol should still have access to the reserved detail slots.
      if (error instanceof ApiError && error.message === 'provider_busy') entries.delete(key);
      else entry.until = Date.now() + 3000;
      throw error;
    });
    entries.set(key, entry);
    return entry.promise;
  };
}

async function readJSON(response, maxBytes) {
  if (response.status !== 200 || Number(response.headers.get('content-length')) > maxBytes) {
    await response.body?.cancel();
    throw new Error();
  }
  let length = 0;
  const chunks = [];
  for await (const part of response.body) {
    length += part.length;
    if (length > maxBytes) throw new Error();
    chunks.push(part);
  }
  return JSON.parse(Buffer.concat(chunks).toString('utf8'));
}

function quote(item, data) {
  const last = price(data.LASTTRADEPRICE);
  const asOf = timestamp(data.LASTTRADETIME);
  if (!last || !asOf) return null;
  const previousClose = price(data.CLOSE);
  const change = number(data.PRICECHANGE) ?? (previousClose ? +(last - previousClose).toFixed(4) : null);
  return {
    symbol: item.symbol, name: item.name, price: last, previousClose, change, asOf,
    changePercent: number(data.PRICECHANGEPERCENTAGE) ?? (previousClose ? change * 100 / previousClose : null),
    open: price(data.OPEN), high: price(data.HIGH), low: price(data.LOW),
    volume: item.isIndex ? null : number(data.TOTALQTYTRADED),
    fiftyTwoWeekHigh: item.fiftyTwoWeekHigh ?? null, fiftyTwoWeekLow: item.fiftyTwoWeekLow ?? null
  };
}

function params(item) {
  return item.isIndex
    ? { exchange: item.exchange + '_IDX', instrumentIdentifier: item.name }
    : { exchange: item.exchange, instrumentIdentifier: item.symbol };
}

function createMarket(env, request = fetch) {
  const base = env.GDF_BASE_URL;
  const key = env.GDF_KEY;
  if (!!base !== !!key) throw new Error('Configure both GDF_BASE_URL and GDF_KEY.');
  if (base) {
    if (!URL.canParse(base)) throw new Error('Invalid GDF_BASE_URL.');
    const url = new URL(base);
    if (url.protocol !== 'https:' || url.username || url.password || url.search || url.hash) {
      throw new Error('GDF_BASE_URL must be a clean HTTPS endpoint.');
    }
  }
  const allowed = (env.GDF_INDICES ?? 'NIFTY,SENSEX,BANKNIFTY').split(',').map(x => x.trim()).filter(Boolean);
  if (allowed.some(symbol => !indexSymbols.has(symbol))) {
    throw new Error('Unknown symbol in GDF_INDICES.');
  }
  const featured = [...instruments, ...indices.filter(index => allowed.includes(index.symbol))];
  const featuredBySymbol = new Map(featured.map(item => [item.symbol, item]));
  const defaultSymbols = [...featuredBySymbol.keys()];
  const maxCalls = Number(env.PROVIDER_CALLS_PER_MINUTE || 120);
  if (!Number.isSafeInteger(maxCalls) || maxCalls < 1) throw new Error('Invalid provider call limit.');
  const providerTimeout = Number(env.PROVIDER_TIMEOUT_MS || 6500);
  if (!Number.isSafeInteger(providerTimeout) || providerTimeout < 1 || providerTimeout > 6500) {
    throw new Error('PROVIDER_TIMEOUT_MS must be an integer between 1 and 6500.');
  }
  const previewTimeout = Number(env.PREVIEW_TIMEOUT_MS || 12000);
  if (!Number.isSafeInteger(previewTimeout) || previewTimeout < 1 || previewTimeout > 13000) {
    throw new Error('PREVIEW_TIMEOUT_MS must be an integer between 1 and 13000.');
  }
  const cached = makeCache(512);
  const catalogCache = makeCache(1);
  const quoteCache = makeCache(4096);
  const pending = new Map();
  const calls = [];
  let active = 0;

  async function provider(method, values, preview = false) {
    if (!base) throw new ApiError(503, 'market_unconfigured');
    const now = Date.now();
    while (calls.length && calls[0] <= now - 60000) calls.shift();
    if (calls.length >= maxCalls) {
      throw new ApiError(503, 'provider_busy', Math.ceil((calls[0] + 60000 - now) / 1000));
    }
    // Keep capacity available for quotes and detail screens during a burst of previews.
    if (active >= (preview ? 8 : 12)) throw new ApiError(503, 'provider_busy', 3);
    const signal = AbortSignal.timeout(providerTimeout);
    calls.push(now);
    active++;
    try {
      const url = new URL(method + '/', base.endsWith('/') ? base : base + '/');
      // The REST protocol reserves raw '+' for separating identifiers. Spaces inside
      // an individual index name must be sent as %20 instead.
      url.search = Object.entries({ accessKey: key, ...values }).map(([name, value]) => {
        const encoded = Array.isArray(value) ? value.map(encodeURIComponent).join('+') : encodeURIComponent(value);
        return name + '=' + encoded;
      }).join('&');
      const response = await request(url, {
        signal, redirect: 'error', headers: { Accept: 'application/json' }
      });
      const result = await readJSON(response, method === 'GetInstruments' ? 12 * 1024 * 1024 : 1024 * 1024);
      return Array.isArray(result) ? result : fields(result);
    } catch {
      // Vendor diagnostics and the request URL may contain the subscription key.
      if (signal.aborted) throw new ApiError(504, 'provider_timeout', 3);
      throw new ApiError(502, 'provider_unavailable');
    } finally { active--; }
  }

  function catalog() {
    return catalogCache('directory', 6 * 3600000, async () => {
      const data = await provider('GetInstruments', { exchange: 'NSE', series: 'EQ', detailedInfo: true });
      const rows = Array.isArray(data) ? data : data.INSTRUMENTS;
      if (!Array.isArray(rows) || !rows.length) throw new ApiError(502, 'directory_unavailable');
      const directory = new Map(featuredBySymbol);
      let sample;
      for (const row of rows) {
        const record = fields(row);
        const symbol = text(record.IDENTIFIER, 20);
        if (!symbolPattern.test(symbol) || (record.SERIES && record.SERIES !== 'EQ') ||
            (record.EXCHANGE && record.EXCHANGE !== 'NSE') || indexSymbols.has(symbol)) continue;
        const known = directory.get(symbol);
        if (!sample || (!featuredBySymbol.has(sample) && featuredBySymbol.has(symbol))) sample = symbol;
        directory.set(symbol, {
          symbol, name: known?.name || text(record.DESCRIPTION, 180) || symbol,
          sector: known?.sector || text(record.SECTOR, 80) || 'Equity', exchange: 'NSE', isIndex: false,
          fiftyTwoWeekHigh: price(record['52WEEKHIGH']), fiftyTwoWeekLow: price(record['52WEEKLOW'])
        });
      }
      if (!sample) throw new ApiError(502, 'directory_unavailable');
      return { bySymbol: directory, rows: [...directory.values()], sample };
    });
  }

  async function lookup(symbols) {
    if (!base) throw new ApiError(503, 'market_unconfigured');
    // Featured prices should remain available even when the directory service is down.
    const { bySymbol } = await catalog().catch(error => {
      // A directory outage does not mean an unlisted symbol is unsupported.
      if (!symbols.some(symbol => featuredBySymbol.has(symbol))) throw error;
      return { bySymbol: featuredBySymbol };
    });
    const items = symbols.map(symbol => bySymbol.get(symbol)).filter(Boolean);
    if (!items.length) throw new ApiError(404, 'symbol_unavailable');
    return items;
  }

  async function status() {
    // Give the queued quote batches first use of a limited provider quota.
    await nextTurn();
    const data = await provider('GetMarketMessages', { exchange: 'NSE' });
    let latest = 0, state = 'unknown';
    const today = indiaDay.format(Date.now());
    for (const row of data.MESSAGES ?? []) {
      const item = fields(row);
      const time = timestamp(item.SERVERTIME);
      const session = /^(?:normal market|special session) (open|close|closed)$/i.exec(item.MARKETTYPE?.trim());
      if (session && time > latest && indiaDay.format(time) === today) {
        latest = time;
        state = session[1].toLowerCase() === 'open' ? 'open' : 'closed';
      }
    }
    return state;
  }

  async function batch(exchange, byId) {
    const records = await provider('GetLastQuoteArray', {
      exchange, instrumentIdentifiers: [...byId.keys()]
    });
    const rows = Array.isArray(records) ? records : records.RESULT;
    if (!Array.isArray(rows)) throw new ApiError(502, 'quotes_unavailable');
    const values = new Map();
    for (const row of rows) {
      const data = fields(row);
      const item = byId.get(data.INSTRUMENTIDENTIFIER);
      if (!item || (data.EXCHANGE && data.EXCHANGE !== exchange)) continue;
      const value = quote(item, data);
      if (value) values.set(item.symbol, value);
    }
    return values;
  }

  // Only misses enter the queue. Overlapping watchlists share per-symbol promises,
  // while different symbols can share an exchange request on the same event-loop turn.
  async function loadQuote(item) {
    const { exchange, instrumentIdentifier } = params(item);
    let group = pending.get(exchange);
    if (!group) {
      const items = new Map();
      const result = nextTurn().then(() => {
        if (pending.get(exchange) === group) pending.delete(exchange);
        return batch(exchange, items);
      });
      group = { items, result };
      pending.set(exchange, group);
    }
    group.items.set(instrumentIdentifier, item);
    if (group.items.size === 25) pending.delete(exchange);
    return (await group.result).get(item.symbol);
  }

  function requestedQuote(item) {
    return quoteCache(item.symbol, 4500, () => loadQuote(item));
  }

  // A process check must not spend provider quota. A separate readiness probe
  // checks the actual directory and one listed equity using the normal shared caches.
  const probe = makeCache(1);
  function ready() {
    return probe('ready', 30000, async () => {
      const { bySymbol, sample } = await catalog();
      if (!await requestedQuote(bySymbol.get(sample))) throw new ApiError(502, 'quotes_unavailable');
      return { ok: true, marketConfigured: true, checkedAt: Date.now() };
    });
  }

  async function quotes(symbols = defaultSymbols) {
    const items = await lookup(symbols);
    const requests = items.map(requestedQuote);
    const [state, results] = await Promise.all([
      cached('status', 60000, status).catch(() => 'unknown'), Promise.allSettled(requests)
    ]);
    const values = results.filter(r => r.status === 'fulfilled' && r.value).map(r => r.value);
    if (!values.length) {
      const transient = results.find(r => r.reason instanceof ApiError && r.reason.status >= 503);
      throw transient?.reason ?? new ApiError(502, 'quotes_unavailable');
    }
    const quotes = Object.fromEntries(values.map(value => [value.symbol, value]));
    return {
      ...feed, status: state, refreshMs: 5000, delayLabel: env.DELAY_LABEL || 'Provider feed',
      asOf: Math.max(...values.map(value => value.asOf)), quotes,
      missingSymbols: symbols.filter(symbol => !Object.hasOwn(quotes, symbol))
    };
  }

  async function history(symbol, range) {
    const [item] = await lookup([symbol]);
    return historyFor(item, range);
  }

  function historyFor(item, range, preview = false) {
    const { symbol } = item;
    return cached('history/' + symbol + '/' + range, range === '1D' ? 12000 : 120000, async () => {
      const spec = ranges.get(range);
      const data = await provider('GetHistory', { ...params(item), ...spec }, preview);
      if (!Array.isArray(data.OHLC)) throw new ApiError(502, 'history_unavailable');
      const unique = new Map();
      for (const entry of data.OHLC) {
        const row = fields(entry);
        const time = timestamp(row.LASTTRADETIME);
        const close = price(row.CLOSE);
        if (!time || !close) continue;
        unique.set(time, { time, price: close, close, open: price(row.OPEN), high: price(row.HIGH),
          low: price(row.LOW), volume: number(row.TRADEDQTY) });
      }
      let points = [...unique.values()].sort((a, b) => a.time - b.time);
      if (range === '1D' && points.length) {
        const lastDay = indiaDay.format(points.at(-1).time);
        points = points.filter(p => indiaDay.format(p.time) === lastDay);
      }
      return { ...feed, symbol, range, points: points.slice(-spec.max) };
    });
  }

  async function previews(symbols) {
    const results = Object.create(null);
    let stopped = false, timer, problem;
    // Include the initial catalog lookup in the total budget. Never cancel a
    // shared provider request just because this particular caller timed out.
    async function run() {
      const items = await lookup(symbols);
      async function collect() {
        while (!stopped && items.length) {
          const item = items.shift();
          try {
            const row = await historyFor(item, '1M', true);
            if (!stopped && row.points.length >= 2) results[item.symbol] = row;
          } catch (error) {
            if (!(error instanceof ApiError)) throw error;
            if (error.status >= 503) problem = error;
          }
        }
      }
      await Promise.all(Array.from({ length: Math.min(4, items.length) }, collect));
    }
    const deadline = new Promise(resolve => {
      timer = setTimeout(() => {
        problem = new ApiError(504, 'provider_timeout', 3);
        resolve();
      }, previewTimeout);
    });
    try { await Promise.race([run(), deadline]); }
    finally {
      stopped = true;
      clearTimeout(timer);
    }
    if (!Object.keys(results).length) throw problem ?? new ApiError(502, 'history_unavailable');
    return results;
  }

  return { quotes, history, previews, ready, directory: async () => (await catalog()).rows, configured: !!base };
}

module.exports = { createMarket, ranges, symbolPattern, ApiError, makeCache, text };
