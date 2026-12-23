'use strict';

const http = require('node:http');
const fs = require('node:fs/promises');
const { isIP } = require('node:net');
const { createMarket, ApiError, ranges, symbolPattern, makeCache, text } = require('./market.cjs');

function symbol(value) {
  if (!value || !symbolPattern.test(value)) throw new ApiError(400, 'invalid_symbol');
  return value;
}

function headline(row) {
  const title = text(row?.title, 240);
  const source = text(row?.source, 100);
  const link = text(row?.url, 2048);
  const time = row?.time;
  const id = row?.symbol ?? '';
  if (!title || !source || !URL.canParse(link) || (id && !symbolPattern.test(id)) ||
      typeof id !== 'string' || !Number.isSafeInteger(time) || time < 1e12 || time > 9e12) return null;
  const url = new URL(link);
  if (url.protocol !== 'https:' || url.username || url.password) return null;
  return { symbol: id, title, url: url.href, source, time };
}

// Publishers supply licensed JSON files and replace them atomically as content changes.
async function readContent(file) {
  if (!file) return [];
  let source;
  try {
    // Stat and read the same file even if a publisher replaces it in between.
    source = await fs.open(file, 'r');
    const stat = await source.stat();
    if (!stat.isFile() || stat.size > 2097152) throw new Error();
    const rows = JSON.parse((await source.readFile('utf8')).replace(/^\uFEFF/, ''));
    if (!Array.isArray(rows)) throw new Error();
    return rows.map(headline).filter(Boolean);
  } catch {
    throw new ApiError(503, 'content_unavailable');
  } finally {
    await source?.close();
  }
}

async function contentIndex(file, news) {
  const rows = await readContent(file);
  rows.sort((a, b) => news ? b.time - a.time : a.time - b.time);
  const index = Map.groupBy(rows, row => row.symbol);
  index.set(null, rows);
  return index;
}

function visibleRows(rows, news) {
  // Recompute visibility on every request, including across IST midnight.
  const now = Date.now();
  const day = 86400000, offset = 19800000;
  const cutoff = news ? now : Math.floor((now + offset) / day) * day - offset;
  let low = 0, high = rows.length;
  while (low < high) {
    const mid = Math.floor((low + high) / 2);
    if (news ? rows[mid].time > cutoff : rows[mid].time < cutoff) low = mid + 1;
    else high = mid;
  }
  return rows.slice(low, low + 100);
}

function createLimiter(env) {
  const limit = Number(env.CLIENT_REQUESTS_PER_MINUTE || 90);
  if (!Number.isSafeInteger(limit) || limit < 1) throw new Error('Invalid client request limit.');
  const proxy = env.TRUSTED_PROXY_IP;
  if (proxy && !isIP(proxy)) throw new Error('TRUSTED_PROXY_IP must be a single IP.');
  const buckets = new Map();
  let windowEnd = 0;
  return req => {
    const now = Date.now();
    if (now >= windowEnd) {
      buckets.clear();
      windowEnd = now + 60000;
    }
    const peer = req.socket.remoteAddress;
    const real = req.headers['x-real-ip'];
    const addr = proxy && proxy === peer && isIP(real) ? real : peer;
    const requests = (buckets.get(addr) || 0) + 1;
    if (requests > limit || (requests === 1 && buckets.size >= 20000)) {
      throw new ApiError(429, 'rate_limited', Math.ceil((windowEnd - now) / 1000));
    }
    buckets.set(addr, requests);
  };
}

function checkParams(params, names) {
  for (const key of params.keys()) {
    if (!names.includes(key) || params.getAll(key).length !== 1) throw new ApiError(400, 'invalid_query');
  }
}

function createServer(env = process.env, request = fetch) {
  const market = createMarket(env, request);
  const rateLimit = createLimiter(env);
  const cached = makeCache(2);
  const directoryJson = new WeakMap();
  const sources = { news: env.NEWS_FILE, events: env.EVENTS_FILE };

  async function route(req) {
    if (req.method !== 'GET') throw new ApiError(405, 'get_only');
    if (req.url.length > 6500) throw new ApiError(414, 'query_too_long');
    if (!req.url.startsWith('/') || req.url.startsWith('//')) throw new ApiError(400, 'invalid_path');
    const { pathname: path, searchParams: params } = new URL(req.url, 'http://localhost');
    if (path === '/healthz') return { ok: true, marketConfigured: market.configured };
    rateLimit(req);
    if (path === '/readyz') {
      checkParams(params, []);
      try { return await market.ready(); }
      catch (error) {
        if (!(error instanceof ApiError)) throw error;
        // Readiness remains a 503 until the normal market adapter is usable.
        throw new ApiError(503, error.message, error.retryAfter ?? 3);
      }
    }
    if (path === '/v1/quotes') {
      checkParams(params, ['symbols']);
      if (!params.has('symbols')) return market.quotes();
      const tickers = params.get('symbols').split(',');
      if (tickers.length > 100) throw new ApiError(400, 'too_many_symbols');
      return market.quotes([...new Set(tickers.map(symbol))]);
    }
    if (path === '/v1/history') {
      checkParams(params, ['symbol', 'range']);
      const range = params.get('range');
      if (!ranges.has(range)) throw new ApiError(400, 'invalid_range');
      return market.history(symbol(params.get('symbol')), range);
    }
    if (path === '/v1/previews') {
      checkParams(params, ['symbols']);
      const tickers = new Set((params.get('symbols') ?? '').split(',').map(symbol));
      if (tickers.size > 12) throw new ApiError(400, 'too_many_symbols');
      return market.previews([...tickers]);
    }
    if (path === '/v1/directory') {
      checkParams(params, []);
      // A refresh replaces the array, so the encoded directory expires with it.
      const rows = await market.directory();
      if (!directoryJson.has(rows)) directoryJson.set(rows, JSON.stringify(rows));
      return directoryJson.get(rows);
    }
    if (path === '/v1/news' || path === '/v1/events') {
      checkParams(params, ['symbol']);
      const type = path.split('/').pop();
      const ticker = params.has('symbol') ? symbol(params.get('symbol')) : null;
      const news = type === 'news';
      const index = await cached(type, 60000, () => contentIndex(sources[type], news));
      return visibleRows(index.get(ticker) ?? [], news);
    }
    throw new ApiError(404, 'not_found');
  }

  const server = http.createServer({
    headersTimeout: 10000, requestTimeout: 15000, keepAliveTimeout: 5000,
    maxHeaderSize: 16384, requireHostHeader: true
  }, async (req, res) => {
    res.setHeader('Content-Type', 'application/json; charset=utf-8');
    res.setHeader('Cache-Control', 'no-store');
    res.setHeader('X-Content-Type-Options', 'nosniff');
    try {
      const result = await route(req);
      res.end(typeof result === 'string' ? result : JSON.stringify(result));
    } catch (error) {
      const known = error instanceof ApiError;
      res.statusCode = known ? error.status : 500;
      if (res.statusCode === 405) res.setHeader('Allow', 'GET');
      if (known && error.retryAfter) res.setHeader('Retry-After', String(error.retryAfter));
      const body = { error: known ? error.message : 'internal_error' };
      if (req.url === '/readyz') Object.assign(body, { ok: false, marketConfigured: market.configured });
      res.end(JSON.stringify(body));
    }
  });
  server.maxConnections = 500;
  return server;
}

if (require.main === module) {
  const host = process.env.HOST || '127.0.0.1';
  const port = Number(process.env.PORT || 8080);
  if (!Number.isInteger(port) || port < 1 || port > 65535) throw new Error('Invalid PORT.');
  const app = createServer();
  app.listen(port, host, () => console.log('Market API listening on %s port %d', host, port));
  function shutdown() {
    const stop = setTimeout(() => app.closeAllConnections(), 15000);
    stop.unref();
    app.close(() => clearTimeout(stop));
  }
  for (const signal of ['SIGINT', 'SIGTERM']) process.once(signal, shutdown);
}

module.exports = { createServer };
