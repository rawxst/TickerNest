(() => {
  'use strict';

  const { MarketData, NativeEngine } = window;
  const page = new URLSearchParams(window.location.search);
  const generation = page.get('generation');
  const featured = new Set([...MarketData.stocks, ...MarketData.indices].map(item => item.symbol));
  const indexSymbols = new Set(MarketData.indices.map(item => item.symbol));

  function instrument(item) {
    return {
      symbol: item.symbol,
      name: item.name,
      shortName: item.shortName,
      exchange: item.exchange,
      sector: item.sector || 'Equity',
      initials: item.initials || item.symbol.slice(0, 2),
      aliases: item.aliases,
      color: item.color,
      isIndex: indexSymbols.has(item.symbol),
      publicOnly: item.publicOnly === true,
      featured: featured.has(item.symbol)
    };
  }

  const defaults = [...MarketData.stocks, ...MarketData.indices].map(instrument);

  function previousStorage() {
    if (page.get('migrate') !== '1') return {};
    const storage = {};
    for (const [name, key] of [
      ['watchlist', 'stockTracker.watchlist.v1'],
      ['alerts', 'stock-tracker.alerts.v1']
    ]) {
      try {
        const value = JSON.parse(window.localStorage.getItem(key));
        if (Array.isArray(value)) storage[name] = value;
      } catch {
        // Corrupt or unavailable WebView storage does not prevent market data.
      }
    }
    return storage;
  }

  async function directory(ticket) {
    try {
      const entries = await MarketData.directory();
      const all = new Map(defaults.map(item => [item.symbol, item]));
      for (const entry of entries) {
        if (!all.has(entry.symbol)) all.set(entry.symbol, instrument(entry));
      }
      NativeEngine.directory(generation, ticket, JSON.stringify([...all.values()]));
    } catch {
      NativeEngine.directory(generation, ticket, '');
    }
  }

  function snapshot(symbols) {
    const extra = [...new Set(symbols)].filter(symbol => !featured.has(symbol));
    // Providers batch after adding featured stocks, once per snapshot.
    return MarketData.quoteFeed(extra);
  }

  async function refresh(ticket, symbols) {
    try {
      const result = await snapshot(symbols);
      NativeEngine.quotes(generation, ticket, JSON.stringify(result));
    } catch {
      NativeEngine.quotes(generation, ticket, '');
    }
  }

  async function historyPayload(symbol, range) {
    try {
      return JSON.stringify(await MarketData.historyFeed(symbol, range));
    } catch {
      return '{"points":[]}';
    }
  }

  async function history(ticket, symbol, range) {
    NativeEngine.history(generation, ticket, await historyPayload(symbol, range));
  }

  const previewSlots = [Promise.resolve(), Promise.resolve(), Promise.resolve()];
  let latestPreview;

  async function previews(ticket, symbols) {
    latestPreview = ticket;
    const pending = [...new Set(symbols)].slice(0, 12);
    const result = Object.create(null);
    // Reuse the three workers across screen changes and drop superseded work.
    await Promise.all(previewSlots.map((slot, i) => {
      previewSlots[i] = slot.then(async () => {
        while (ticket === latestPreview && pending.length) {
          const symbol = pending.shift();
          try {
            result[symbol] = await MarketData.historyFeed(symbol, '1M', { preview: true });
          } catch {
            // One missing series must not block the remaining visible rows.
          }
        }
      });
      return previewSlots[i];
    }));
    if (ticket === latestPreview) NativeEngine.previews(generation, ticket, JSON.stringify(result));
  }

  window.TrackerEngine = { directory, refresh, history, previews };
  NativeEngine.ready(generation, JSON.stringify(previousStorage()), JSON.stringify(defaults));
})();
