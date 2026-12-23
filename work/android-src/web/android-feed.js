(() => {
  'use strict';

  const appOrigin = 'https://appassets.androidplatform.net';
  if (window.location.origin !== appOrigin) return;

  const directoryUrl = 'https://nsearchives.nseindia.com/content/equities/EQUITY_L.csv';
  const endpoints = new Map([
    ['https://mcp.nseindia.in/cmmkt/mcp', '/bridge/market'],
    ['https://mcp.nseindia.in/bhavcopy/cm/mcp', '/bridge/history'],
    [directoryUrl, '/bridge/directory']
  ]);
  const browserFetch = window.fetch.bind(window);

  // A WebView subresource request exposes request headers to the native bridge,
  // while the body of a POST request is unavailable to its request interceptor.
  window.fetch = (input, options = {}) => {
    const address = typeof input === 'string' ? input : input?.href ?? input?.url;
    const route = endpoints.get(address);
    if (!route) return browserFetch(input, options);

    const headers = new Headers();
    if (address !== directoryUrl) {
      if (options.method !== 'POST' || typeof options.body !== 'string') {
        return Promise.reject(new TypeError('Expected an NSE JSON-RPC request.'));
      }
      const requestHeaders = new Headers(options.headers);
      for (const name of ['Mcp-Session-Id', 'MCP-Protocol-Version']) {
        const value = requestHeaders.get(name);
        if (value !== null) headers.set(name, value);
      }
      let bytes = '';
      for (const byte of new TextEncoder().encode(options.body)) bytes += String.fromCharCode(byte);
      headers.set('X-Tracker-Body', btoa(bytes));
    }
    return browserFetch(appOrigin + route, {
      method: 'GET',
      headers,
      cache: 'no-store',
      signal: options.signal
    });
  };

  const { MarketData } = window;
  const instruments = new Map([...MarketData.stocks, ...MarketData.indices].map(item => [item.symbol, item]));
  const subscribed = window.FeedSettings?.usingSubscription() === true;
  const feed = subscribed ? window.createGdfFeed() : window.createPublicFeed({ maxExtraStocks: Infinity });
  const directoryKey = 'stockTracker.nseDirectory.v1';
  const directoryTtl = 86_400_000;
  let directoryTask;
  let directoryExpires = 0;

  function parseDirectory(csv) {
    const entries = new Map();
    const rows = csv.split(/\r?\n/);
    for (const row of rows.slice(1)) {
      const match = /^([A-Z0-9&.-]{1,20}),(?:"((?:[^"]|"")*)"|([^,]+)),\s*EQ,/.exec(row);
      if (!match || instruments.has(match[1])) continue;
      const symbol = match[1];
      const name = (match[2] ?? match[3]).replaceAll('""', '"').trim();
      if (name) entries.set(symbol, { symbol, name, exchange: 'NSE' });
    }
    if (!entries.size) throw new Error('Invalid stock directory.');
    return entries;
  }

  async function fetchDirectory() {
    // Re-parse saved data with the same validation and current featured list.
    try {
      const saved = JSON.parse(window.localStorage.getItem(directoryKey));
      const age = Date.now() - saved?.time;
      if (Number.isFinite(saved?.time) && age >= 0 && age < directoryTtl) {
        const entries = parseDirectory(saved.csv);
        directoryExpires = saved.time + directoryTtl;
        return entries;
      }
    } catch {
      // Storage may be unavailable or contain an incomplete directory.
    }
    const response = await fetch(directoryUrl, { signal: AbortSignal.timeout(9000) });
    if (!response.ok) throw new Error('Stock directory unavailable.');
    const csv = await response.text();
    const entries = parseDirectory(csv);
    const time = Date.now();
    directoryExpires = time + directoryTtl;
    try {
      window.localStorage.setItem(directoryKey, JSON.stringify({ time, csv }));
    } catch {
      // The in-memory directory remains usable if storage is full.
    }
    return entries;
  }

  function stockDirectory() {
    if (directoryTask && Date.now() < directoryExpires) return directoryTask;
    directoryExpires = Infinity;
    directoryTask = fetchDirectory().catch(error => {
      directoryExpires = Date.now() + 5000;
      throw error;
    });
    return directoryTask;
  }

  MarketData.directory = async () => [...(await stockDirectory()).values()];

  MarketData.quoteFeed = async (symbols = []) => {
    if (!symbols.length) return feed.loadQuotes();
    const entries = await stockDirectory().catch(() => new Map());
    const extras = [...new Set(symbols)].flatMap(symbol => {
      const entry = entries.get(symbol);
      return entry ? [entry] : [];
    });
    return feed.loadQuotes(extras);
  };

  MarketData.historyFeed = async (symbol, range, options) => {
    const instrument = instruments.get(symbol) ?? (await stockDirectory()).get(symbol);
    if (!instrument || (!subscribed && instrument.exchange !== 'NSE')) {
      throw new Error('This instrument is unavailable on the selected feed.');
    }
    return feed.loadHistory(instrument, range, options);
  };
})();
