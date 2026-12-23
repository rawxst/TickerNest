(() => {
  'use strict';

  const provider = 'Global Datafeeds';
  const feed = { mode: 'live', feedType: 'gdf', provider };
  const indiaDay = new Intl.DateTimeFormat('en-CA', { timeZone: 'Asia/Kolkata', dateStyle: 'short' });
  const ranges = new Map([
    ['1D', { periodicity: 'MINUTE', period: 5, max: 80 }],
    ['1W', { periodicity: 'DAY', period: 1, max: 5 }],
    ['1M', { periodicity: 'DAY', period: 1, max: 22 }],
    ['3M', { periodicity: 'DAY', period: 1, max: 65 }],
    ['1Y', { periodicity: 'WEEK', period: 1, max: 52 }]
  ]);
  const methods = new Set(['GetLastQuoteArray', 'GetHistory', 'GetMarketMessages']);
  const batchSize = 25;

  function number(value) {
    if (typeof value !== 'number' && (typeof value !== 'string' || !value.trim())) return null;
    const parsed = Number(value);
    return Number.isFinite(parsed) ? parsed : null;
  }

  function epochMilliseconds(value) {
    const parsed = number(value);
    if (parsed === null || parsed <= 0) return null;
    return parsed < 1e12 ? parsed * 1000 : parsed;
  }

  function normalizeRecord(record) {
    return Object.fromEntries(Object.entries(record ?? {}).map(([key, value]) => [key.toUpperCase(), value]));
  }

  function normalizeQuote(data, instrument) {
    const price = number(data.LASTTRADEPRICE);
    if (price === null || price <= 0) return null;

    const previousClose = number(data.CLOSE);
    const change = number(data.PRICECHANGE) ?? (previousClose > 0 ? price - previousClose : null);
    const changePercent = number(data.PRICECHANGEPERCENTAGE) ?? (previousClose > 0 ? change * 100 / previousClose : null);
    return {
      symbol: instrument.symbol,
      name: instrument.name,
      price, change, changePercent, previousClose,
      open: number(data.OPEN),
      high: number(data.HIGH),
      low: number(data.LOW),
      volume: instrument.providerExchange ? null : number(data.TOTALQTYTRADED),
      asOf: epochMilliseconds(data.LASTTRADETIME)
    };
  }

  async function providerRequest(method, values, identifiers = []) {
    if (!methods.has(method)) throw new Error('Unknown market data request.');
    const params = Object.entries(values).map(([key, value]) => encodeURIComponent(key) + '=' + encodeURIComponent(value));
    if (identifiers.length) {
      params.push('instrumentIdentifiers=' + identifiers.map(encodeURIComponent).join('+'));
    }
    const response = await fetch('/bridge/gdf', {
      method: 'GET',
      headers: { 'X-Tracker-Method': method, 'X-Tracker-Params': params.join('&') },
      cache: 'no-store',
      signal: AbortSignal.timeout(7000)
    });
    if (!response.ok) throw new Error('Global Datafeeds request failed.');
    return response.json();
  }

  async function loadBatch(exchange, requested) {
    const byId = new Map(requested.map(item => [item.providerId ?? item.symbol, item]));
    const response = await providerRequest('GetLastQuoteArray', { exchange }, [...byId.keys()]);
    const records = Array.isArray(response) ? response : normalizeRecord(response).RESULT;
    if (!Array.isArray(records)) throw new Error('Provider stock prices are unavailable.');
    const quotes = new Map();
    for (const record of records) {
      const data = normalizeRecord(record);
      const item = byId.get(data.INSTRUMENTIDENTIFIER);
      if (!item || (data.EXCHANGE && data.EXCHANGE !== exchange)) continue;
      const quote = normalizeQuote(data, item);
      if (quote) quotes.set(item.symbol, quote);
    }
    return quotes;
  }

  async function loadMarketStatus() {
    const record = await providerRequest('GetMarketMessages', { exchange: 'NSE' });
    const messages = normalizeRecord(record).MESSAGES;
    if (!Array.isArray(messages)) return 'unknown';

    let recent = null;
    const now = Date.now();
    const today = indiaDay.format(now);
    for (const message of messages) {
      const data = normalizeRecord(message);
      const time = epochMilliseconds(data.SERVERTIME);
      if (!time || time > now || indiaDay.format(time) !== today) continue;
      const type = String(data.MARKETTYPE ?? '').trim();
      const match = /^(?:normal market|special session) (open|close|closed)$/i.exec(type);
      if (match && (!recent || time >= recent.time)) {
        recent = { time, status: match[1].toLowerCase() === 'open' ? 'open' : 'closed' };
      }
    }
    return recent?.status ?? 'unknown';
  }

  async function history(instrument, range) {
    const record = await providerRequest('GetHistory', {
      ...ranges.get(range),
      exchange: instrument.providerExchange ?? instrument.exchange,
      instrumentIdentifier: instrument.providerId ?? instrument.symbol
    });
    const candles = normalizeRecord(record).OHLC;
    if (!Array.isArray(candles)) throw new Error('Provider price history is unavailable.');
    const unique = new Map();
    for (const candle of candles) {
      const data = normalizeRecord(candle);
      const time = epochMilliseconds(data.LASTTRADETIME);
      const price = number(data.CLOSE);
      if (time && price > 0) unique.set(time, {
        time, price, open: number(data.OPEN), high: number(data.HIGH),
        low: number(data.LOW), volume: number(data.VOLUME)
      });
    }
    let points = [...unique.values()].sort((a, b) => a.time - b.time);
    if (range === '1D' && points.length) {
      const session = indiaDay.format(points.at(-1).time);
      points = points.filter(point => indiaDay.format(point.time) === session);
    }
    return { ...feed, points };
  }

  window.createGdfFeed = () => {
    const { stocks, indices } = window.MarketData;
    const featured = new Map([...stocks, ...indices.filter(index => !index.publicOnly)].map(item => [item.symbol, item]));
    const cache = new Map();
    let nextSweep = 0;

    function cached(key, ttl, load) {
      const now = Date.now();
      const entry = cache.get(key);
      if (entry && entry.expires > now) return entry.result;
      if (cache.size > 150 && now >= nextSweep) {
        nextSweep = now + 4000;
        for (const [name, item] of cache) {
          if (item.expires <= now) cache.delete(name);
        }
      }

      const next = { expires: Infinity };
      next.result = load().then(value => {
        next.expires = Date.now() + ttl;
        return value;
      }, error => {
        next.expires = Date.now() + 5000;
        throw error;
      });
      cache.set(key, next);
      return next.result;
    }

    // Cache each symbol independently so adding a favourite only requests the
    // missing quotes, even when it changes how a list splits into batches.
    function quoteRequests(instruments) {
      const now = Date.now();
      const requests = [];
      const missing = new Map();
      for (const item of instruments) {
        const entry = cache.get('quote/' + item.symbol);
        if (entry && entry.expires > now) {
          requests.push(entry.result);
          continue;
        }
        const exchange = item.providerExchange ?? item.exchange;
        if (!missing.has(exchange)) missing.set(exchange, []);
        missing.get(exchange).push(item);
      }
      for (const [exchange, items] of missing) {
        for (let start = 0; start < items.length; start += batchSize) {
          const batch = items.slice(start, start + batchSize);
          const prices = loadBatch(exchange, batch);
          for (const item of batch) {
            requests.push(cached('quote/' + item.symbol, 4000, async () => (await prices).get(item.symbol)));
          }
        }
      }
      return requests;
    }

    async function loadQuotes(extraStocks = []) {
      const requested = new Map(featured);
      for (const stock of extraStocks) {
        if (stock?.exchange === 'NSE' && typeof stock.symbol === 'string' &&
            /^[A-Z0-9&.-]{1,20}$/.test(stock.symbol) && !requested.has(stock.symbol)) {
          requested.set(stock.symbol, stock);
        }
      }
      const requests = quoteRequests(requested.values());
      const [status, results] = await Promise.all([
        cached('market-status', 60000, loadMarketStatus).catch(() => 'unknown'),
        Promise.allSettled(requests)
      ]);
      const available = results.flatMap(result => result.status === 'fulfilled' && result.value ? [result.value] : []);
      if (!available.length) throw new Error('Global Datafeeds quotes are unavailable.');
      return {
        ...feed, refreshMs: 5000, status,
        asOf: Math.max(0, ...available.map(quote => quote.asOf)) || null,
        quotes: Object.fromEntries(available.map(quote => [quote.symbol, quote]))
      };
    }

    async function loadHistory(instrument, range) {
      if (!instrument || !ranges.has(range)) throw new Error('Choose a stock and a supported chart range.');
      const ttl = range === '1D' ? 12000 : 120000;
      return cached('history/' + instrument.symbol + '/' + range, ttl, () => history(instrument, range));
    }

    return { loadQuotes, loadHistory };
  };
})();
