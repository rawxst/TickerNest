'use strict';

const { stocks, indices } = require('./market-data.js');

const nseLive = 'https://mcp.nseindia.in/cmmkt/mcp';
const nseHistory = 'https://mcp.nseindia.in/bhavcopy/cm/mcp';
const provider = 'NSE India';
const refreshMs = 60_000;
const maxEntries = 256;
const day = 86_400_000;
const indiaOffset = 19_800_000;
const daysByRange = { '1W': 7, '1M': 31, '3M': 93, '1Y': 366 };
const monthNames = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'];
const requestedIndices = indices.filter(index => index.exchange === 'NSE');
const indexNames = new Map(requestedIndices.map(index => [index.name.toUpperCase(), index]));
const quoteOptions = { mode: 'live', feedType: 'public', provider };

function positive(value) {
  return Number.isFinite(value) && value > 0 ? value : null;
}

function instant(value) {
  const parsed = Date.parse(value);
  return Number.isFinite(parsed) ? parsed : null;
}

function indiaDate(time) {
  return new Date(time + indiaOffset).toISOString().slice(0, 10);
}

function indiaTime(value) {
  if (typeof value !== 'string') return null;
  const numericDate = /^(\d{4}-\d{2}-\d{2})[ T](\d{2}:\d{2}(?::\d{2})?)$/.exec(value);
  if (numericDate) return instant(numericDate[1] + 'T' + numericDate[2] + '+05:30');
  const dateWithName = /^(\d{1,2})-([A-Za-z]{3})-(\d{4})\s+(\d{2}:\d{2}(?::\d{2})?)$/.exec(value);
  if (!dateWithName) return null;
  const [, date, month, year, time] = dateWithName;
  const index = monthNames.findIndex(label => label.toUpperCase() === month.toUpperCase());
  if (index < 0) return null;
  return instant(year + '-' + String(index + 1).padStart(2, '0') + '-' + date.padStart(2, '0') + 'T' + time + '+05:30');
}

function indexMarketStatus(data) {
  const explicit = typeof data.marketStatus === 'string' ? data.marketStatus.trim().toLowerCase() : '';
  if (explicit === 'open' || explicit === 'closed') return explicit;
  if (/\b(?:market (?:is )?closed|outside (?:regular )?market hours)\b/i.test(data.warning ?? '')) return 'closed';
  return 'unknown';
}

function quote(instrument, { price, open, high, low, previousClose, volume, asOf }) {
  if (positive(price) === null) return null;
  const hasComparison = positive(previousClose) !== null;
  const change = hasComparison ? Math.round((price - previousClose) * 100) / 100 : null;
  return {
    symbol: instrument.symbol, name: instrument.name, price, change,
    changePercent: hasComparison ? change * 100 / previousClose : null,
    previousClose: positive(previousClose),
    open: positive(open), high: positive(high), low: positive(low),
    volume: Number.isFinite(volume) && volume >= 0 ? volume : null,
    asOf
  };
}

function remember(map, key, value) {
  map.delete(key);
  map.set(key, value);
  if (map.size > maxEntries) map.delete(map.keys().next().value);
}

function connect(url) {
  const version = '2025-03-26';
  const headers = {
    'Content-Type': 'application/json',
    Accept: 'application/json, text/event-stream'
  };
  let nextId = 0;
  let ready;

  async function request(method, params) {
    const notification = method === 'notifications/initialized';
    const id = notification ? undefined : ++nextId;
    const response = await fetch(url, {
      method: 'POST',
      headers,
      body: JSON.stringify({ jsonrpc: '2.0', id, method, params }),
      signal: AbortSignal.timeout(6500),
      redirect: 'error'
    });
    if (!response.ok) throw new Error('NSE India request failed.');
    if (notification) return null;
    if (method === 'initialize') {
      const session = response.headers.get('mcp-session-id');
      if (session) headers['Mcp-Session-Id'] = session;
    }

    let message;
    if (response.headers.get('content-type')?.includes('text/event-stream')) {
      const body = await response.text();
      for (const event of body.split(/\r?\n\r?\n/)) {
        const data = event.split(/\r?\n/).filter(line => line.startsWith('data:'))
          .map(line => line.slice(5).trimStart()).join('\n');
        if (!data) continue;
        const candidate = JSON.parse(data);
        if (candidate.id === id) {
          message = candidate;
          break;
        }
      }
    } else {
      message = await response.json();
    }
    if (message?.id !== id || !message.result) throw new Error('NSE India returned no result.');
    return message.result;
  }

  function initialize() {
    const params = { protocolVersion: version, capabilities: {}, clientInfo: { name: 'Stock Tracker', version: '1.0.0' } };
    return request('initialize', params).then(result => {
      if (result.protocolVersion !== version) throw new Error('Unsupported NSE India MCP protocol version.');
      headers['MCP-Protocol-Version'] = version;
      return request('notifications/initialized');
    }).catch(error => {
      ready = null;
      throw error;
    });
  }

  return async function call(name, args) {
    await (ready ??= initialize());
    const result = await request('tools/call', { name, arguments: args });
    if (result.isError) throw new Error('NSE India data is unavailable.');
    const text = result.content?.find(item => item.type === 'text')?.text;
    const data = result.structuredContent ?? JSON.parse(text ?? 'null');
    if (!data || data.error) throw new Error('NSE India data is unavailable.');
    return data;
  };
}

function createPublicFeed({ maxExtraStocks = 25 } = {}) {
  const marketTool = connect(nseLive);
  const historyTool = connect(nseHistory);
  const dataCache = new Map();
  const pending = new Map();
  const sessions = new Map();
  const catalog = new Map(stocks.map(stock => [stock.symbol, stock]));
  const quoteQueue = [];
  const quoteGroups = new Map();
  let activeQuotes = 0;

  function cached(key, ttl, load) {
    if (pending.has(key)) return pending.get(key);
    const previous = dataCache.get(key);
    if (previous && previous.expires > Date.now()) return previous.promise;
    const entry = {};
    entry.promise = load().then(result => {
      entry.expires = Date.now() + ttl;
      return result;
    }).catch(error => {
      entry.expires = Date.now() + 15_000;
      throw error;
    }).finally(() => {
      pending.delete(key);
      remember(dataCache, key, entry);
    });
    pending.set(key, entry.promise);
    return entry.promise;
  }

  function record(value) {
    if (!value?.asOf) return value;
    const date = indiaDate(value.asOf);
    const previous = sessions.get(value.symbol);
    const points = previous?.date === date ? previous.points : [];
    const openTime = instant(date + 'T09:15:00+05:30');

    if (!points.length && value.open && value.asOf > openTime) {
      points.push({ time: openTime, price: value.open });
    }
    if (!points.length || value.asOf > points.at(-1).time) {
      points.push({ time: value.asOf, price: value.price });
    }
    remember(sessions, value.symbol, { date, points: points.slice(-400) });
    return value;
  }

  // Share six slots across snapshots, single-symbol fallbacks and 1D charts.
  async function stockRequest(tool, args) {
    if (activeQuotes < 6) activeQuotes++;
    else await new Promise(resolve => quoteQueue.push(resolve));
    try {
      return await marketTool(tool, args);
    } finally {
      const next = quoteQueue.shift();
      if (next) next();
      else activeQuotes--;
    }
  }

  async function loadGroup(prefix, symbols) {
    // Wait one microtask to collect cache misses from this snapshot.
    await Promise.resolve();
    const rows = new Map();
    if (symbols.size < 2 || !/^[A-Z0-9]$/.test(prefix)) return rows;
    try {
      const result = await stockRequest('cm_get_equity_stocks', { symbolFilter: prefix, limit: 500 });
      for (const row of result.stocks ?? []) {
        if (row?.series !== 'EQ' || !symbols.has(row.symbol) || !positive(row.lastTradedPrice) ||
            !indiaTime(row.latestTimestamp)) continue;
        rows.set(row.symbol, row);
      }
    } catch {
      // An unavailable list falls back to individual lookups below.
    }
    return rows;
  }

  async function stockRow(symbol) {
    const prefix = symbol[0];
    let group = quoteGroups.get(prefix);
    if (!group) {
      const symbols = new Set();
      const rows = loadGroup(prefix, symbols).finally(() => quoteGroups.delete(prefix));
      group = { symbols, rows };
      quoteGroups.set(prefix, group);
    }
    group.symbols.add(symbol);
    const row = (await group.rows).get(symbol);
    // The prefix endpoint caps results at 500 and can omit a requested stock.
    return row ?? (await stockRequest('cm_get_stock_quote', { symbol })).stock;
  }

  function loadStock(instrument) {
    return cached('quote/' + instrument.symbol, refreshMs - 500, async () => {
      const item = await stockRow(instrument.symbol);
      if (!item || item.symbol !== instrument.symbol || (item.series && item.series !== 'EQ')) return null;
      return record(quote(instrument, {
        price: item.lastTradedPrice,
        previousClose: item.preClosePrice,
        open: item.openPrice,
        high: item.highPrice,
        low: item.lowPrice,
        volume: item.volume,
        asOf: indiaTime(item.latestTimestamp)
      }));
    });
  }

  function loadIndices() {
    return cached('indices', refreshMs - 500, async () => {
      const groups = [{ group: 'derivatives', nameFilter: 'NIFTY' }];
      if (indexNames.has('NIFTY IT')) groups.push({ group: 'sectoral', nameFilter: 'NIFTY IT' });
      const results = await Promise.allSettled(groups.map(group => marketTool('cm_get_live_indices', group)));
      const payloads = results.flatMap(result => result.status === 'fulfilled' ? [result.value] : []);
      const status = payloads.map(indexMarketStatus).find(value => value !== 'unknown') ?? 'unknown';
      const quotes = payloads.flatMap(data =>
        Object.values(data.indices ?? {}).flat().flatMap(item => {
          const instrument = indexNames.get(item.indexName?.toUpperCase());
          if (!instrument) return [];
          const value = record(quote(instrument, {
            price: item.last,
            previousClose: item.previousClose,
            open: item.open,
            high: item.high,
            low: item.low,
            asOf: indiaTime(data.nseTimestamp) ?? indiaTime(item.timeVal)
          }));
          return value ? [{ ...value, trend: sessions.get(value.symbol)?.points ?? [] }] : [];
        }));
      return { status, quotes };
    });
  }

  async function loadQuotes(extraStocks = []) {
    const requested = new Map(catalog);
    for (const stock of extraStocks.slice(0, maxExtraStocks)) {
      if (stock?.exchange === 'NSE' && /^[A-Z0-9&.-]{1,24}$/.test(stock.symbol) && !requested.has(stock.symbol)) {
        requested.set(stock.symbol, stock);
      }
    }
    const indexTask = loadIndices().catch(() => ({ status: 'unknown', quotes: [] }));
    const results = await Promise.allSettled([...requested.values()].map(loadStock));
    const available = results.flatMap(result => result.status === 'fulfilled' && result.value ? [result.value] : []);
    const { status, quotes } = await indexTask;
    available.push(...quotes);
    if (!available.length) throw new Error('NSE India quotes are unavailable.');
    return {
      ...quoteOptions, refreshMs, delayLabel: '1–3 min delay', status,
      asOf: Math.max(0, ...available.map(value => value.asOf)) || null,
      quotes: Object.fromEntries(available.map(value => [value.symbol, value]))
    };
  }

  function corporateActions(symbol, year) {
    const end = Date.now();
    const fromDate = indiaDate(end - (year ? 366 : 93) * day);
    const toDate = indiaDate(end);
    return cached('actions/' + symbol + '/' + fromDate, 15 * 60000, async () => {
      const result = await historyTool('get_corporate_actions', { symbol, fromDate, toDate });
      return { actions: Array.isArray(result.actions) ? result.actions : [], actionWarning: Boolean(result.warning) };
    }).catch(() => ({ actions: [], actionWarning: true }));
  }

  async function dailyHistory(instrument, isIndex, year) {
    const months = year && isIndex ? 12 : 3;
    const tool = isIndex ? 'get_index_history' : 'get_stock_history';
    const target = isIndex ? { indexName: instrument.name } : { symbol: instrument.symbol };
    const points = new Map();
    let endDate = 'today';
    for (let request = 0; request < (year && !isIndex ? 4 : 1); request++) {
      // Stock ranges and previews share the most recent three-month page.
      const key = 'daily/' + instrument.symbol + '/' + months + '/' + endDate;
      const result = await cached(key, 15 * 60000, async () => {
        const page = await historyTool(tool, { ...target, months, endDate });
        if (!Array.isArray(page.data)) throw new Error('NSE India daily closes are unavailable.');
        const dates = new Map();
        for (const row of page.data) {
          if (!/^\d{4}-\d{2}-\d{2}$/.test(row.date) || positive(row.close) === null) continue;
          const time = instant(row.date + 'T15:30:00+05:30');
          if (time) dates.set(time, { time, price: row.close });
        }
        return { dates, next: page.next_end_date };
      });
      for (const [time, point] of result.dates) points.set(time, point);
      if (!result.next || result.next === endDate) break;
      endDate = result.next;
    }
    return [...points.values()].sort((first, second) => first.time - second.time);
  }

  async function loadHistory(instrument, range, { preview = false } = {}) {
    if (instrument.exchange !== 'NSE') throw new Error('This instrument is unavailable on the NSE India feed.');
    const isIndex = indexNames.has(instrument.name.toUpperCase()) || instrument.providerExchange === 'NSE_IDX';
    if (range === '1D') {
      if (!sessions.has(instrument.symbol)) {
        if (isIndex) await loadIndices();
        else await loadStock(instrument);
      }
      return { ...quoteOptions, historyType: 'session-snapshots', points: sessions.get(instrument.symbol)?.points ?? [] };
    }
    const days = daysByRange[range];
    if (!days) throw new Error('This range is unavailable.');
    const [points, details] = await Promise.all([
      dailyHistory(instrument, isIndex, range === '1Y'),
      isIndex || preview ? null : corporateActions(instrument.symbol, range === '1Y')
    ]);
    const firstTime = (points.at(-1)?.time ?? Date.now()) - days * day;
    const visible = points.filter(point => point.time > firstTime);
    if (preview) return { ...quoteOptions, points: visible.map(({ time, price }) => ({ time, price })) };
    const notes = [];
    if (!isIndex) {
      const { actions, actionWarning } = details;
      notes.push('Daily closes are unadjusted for corporate actions.');
      if (actionWarning) notes.push('Corporate action records may be incomplete.');
      else {
        const actionDates = actions.flatMap(action => {
          const time = instant(action.exDate + 'T15:30:00+05:30');
          return time > firstTime && time <= (visible.at(-1)?.time ?? 0) ? [action.exDate] : [];
        });
        if (actionDates.length) notes.push('Corporate action dates in this range: ' + [...new Set(actionDates)].join(', ') + '.');
      }
    }
    return { ...quoteOptions, historyType: 'daily-closes', points: visible, notes };
  }

  return { loadQuotes, loadHistory };
}

module.exports = { createPublicFeed };
