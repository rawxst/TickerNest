(function () {
  'use strict';

  const stocks = [
    { symbol: 'RELIANCE', name: 'Reliance Industries', exchange: 'NSE', sector: 'Energy', color: '#b3924c', initials: 'RI', price: 1245.50, percent: 1.80, volume: 7832000 },
    { symbol: 'TMPV', name: 'Tata Motors Passenger Vehicles', shortName: 'Tata Motors', exchange: 'NSE', sector: 'Automotive', color: '#496fca', initials: 'TM', aliases: ['TATAMOTORS', 'Tata Motors'], price: 315.80, percent: 2.40, volume: 11320000 },
    { symbol: 'INFY', name: 'Infosys', exchange: 'NSE', sector: 'Technology', color: '#387eca', initials: 'IN', price: 1584.25, percent: -0.80, volume: 4600000 },
    { symbol: 'HDFCBANK', name: 'HDFC Bank', exchange: 'NSE', sector: 'Financials', color: '#dc6172', initials: 'HD', price: 976.45, percent: 0.60, volume: 8200000 },
    { symbol: 'TCS', name: 'Tata Consultancy Services', shortName: 'TCS', exchange: 'NSE', sector: 'Technology', color: '#785db8', initials: 'TC', price: 3520.10, percent: 0.38, volume: 2730000 },
    { symbol: 'ICICIBANK', name: 'ICICI Bank', exchange: 'NSE', sector: 'Financials', color: '#c86d41', initials: 'IC', price: 1352.55, percent: -0.24, volume: 7241000 },
    { symbol: 'SBIN', name: 'State Bank of India', shortName: 'State Bank of India', aliases: ['SBI'], exchange: 'NSE', sector: 'Financials', color: '#5075bd', initials: 'SB', price: 842.60, percent: 1.16, volume: 9870000 },
    { symbol: 'BHARTIARTL', name: 'Bharti Airtel', aliases: ['Airtel'], exchange: 'NSE', sector: 'Telecom', color: '#cb5966', initials: 'BA', price: 1658.30, percent: -0.45, volume: 3840000 },
    { symbol: 'ITC', name: 'ITC', exchange: 'NSE', sector: 'Consumer goods', color: '#51769d', initials: 'IT', price: 431.35, percent: 0.85, volume: 5040000 },
    { symbol: 'LT', name: 'Larsen & Toubro', aliases: ['L&T'], exchange: 'NSE', sector: 'Industrials', color: '#577eae', initials: 'LT', price: 3641.85, percent: -0.53, volume: 2560000 }
  ];

  const indices = [
    { symbol: 'NIFTY', name: 'NIFTY 50', exchange: 'NSE', sector: 'Index', color: '#5180c0', initials: 'N', providerId: 'NIFTY 50', providerExchange: 'NSE_IDX', price: 24682.45, percent: 0.72 },
    { symbol: 'SENSEX', name: 'SENSEX', exchange: 'BSE', sector: 'Index', color: '#9070ba', initials: 'S', providerId: 'SENSEX', providerExchange: 'BSE_IDX', price: 81265.20, percent: 0.64 },
    { symbol: 'BANKNIFTY', name: 'NIFTY BANK', exchange: 'NSE', sector: 'Index', color: '#619888', initials: 'B', providerId: 'NIFTY BANK', providerExchange: 'NSE_IDX', price: 52980.65, percent: -0.18 },
    { symbol: 'NIFTYIT', name: 'NIFTY IT', exchange: 'NSE', sector: 'Index', initials: 'IT', providerId: 'NIFTY IT', providerExchange: 'NSE_IDX', publicOnly: true }
  ];

  const instruments = [...stocks, ...indices.filter(index => !index.publicOnly)];
  const catalog = new Map(instruments.map(instrument => [instrument.symbol, instrument]));
  const minute = 60_000;
  const day = 24 * 60 * minute;
  const initialTime = Date.parse('2026-12-18T15:15:00+05:30');
  const dayStart = Date.parse('2026-12-18T09:15:00+05:30');
  const rounding = value => Math.round(value * 100) / 100;
  const swings = [0.006, 0.013, 0.009, -0.005, -0.013, -0.008, 0.003, 0];
  let demoStep = 0;

  const intradayShape = [
    0.02, -0.06, 0.09, 0.00, -0.20, -0.27, -0.13, -0.17, -0.05, 0.08,
    0.02, 0.12, 0.37, 0.32, 0.52, 0.43, 0.49, 0.31, 0.47, 0.65,
    0.58, 0.73, 0.61, 0.37, 0.45, 0.57, 0.47, 0.69, 0.64, 0.83,
    0.76, 0.96, 0.84, 0.88, 1.14, 0.92, 1.12, 0.95, 1.04, 1.00
  ];

  function sampleIntraday(instrument) {
    const index = instruments.indexOf(instrument);
    const baseline = instrument.price / (1 + instrument.percent / 100);
    const movement = instrument.price - baseline;
    return intradayShape.map((level, point) => {
      const variation = index && point < intradayShape.length - 1
        ? Math.sin(point * 1.4 + index * 0.9) * instrument.price * 0.0013
        : 0;
      return {
        time: Math.round(dayStart + point * (initialTime - dayStart) / (intradayShape.length - 1)),
        price: rounding(baseline + level * movement + variation)
      };
    });
  }

  function demoPrice(instrument, step) {
    if (!step) return instrument.price;
    const cycle = Math.floor((step - 1) / swings.length);
    const index = instruments.indexOf(instrument);
    const sign = index % 3 === 2 ? -1 : 1;
    const swing = swings[(step - 1) % swings.length] * sign;
    return rounding(instrument.price * (1 + swing * (0.6 + (index % 4) * 0.12) + cycle % 3 * 0.0003));
  }

  function demoTime(step) {
    return initialTime + step * minute;
  }

  function demoIntraday(instrument) {
    const points = sampleIntraday(instrument);
    for (let step = Math.max(1, demoStep - 119); step <= demoStep; step += 1) {
      points.push({ time: demoTime(step), price: demoPrice(instrument, step) });
    }
    return points;
  }

  function demoQuotes() {
    return Object.fromEntries(instruments.map(instrument => {
      const { symbol, name, volume, percent } = instrument;
      const points = demoIntraday(instrument);
      const historicalPrices = points.map(point => point.price);
      const price = points.at(-1).price;
      const previousClose = rounding(instrument.price / (1 + percent / 100));
      const change = rounding(price - previousClose);
      return [symbol, {
        symbol, name, price, change, previousClose,
        changePercent: rounding(change * 100 / previousClose),
        open: points[0].price,
        high: Math.max(...historicalPrices),
        low: Math.min(...historicalPrices),
        volume: volume ? volume + demoStep * 33700 : null,
        asOf: demoTime(demoStep)
      }];
    }));
  }

  function demoFeed() {
    return { mode: 'demo', quotes: demoQuotes(), status: 'open', asOf: demoTime(demoStep) };
  }

  function advanceDemo() {
    demoStep += 1;
    return demoFeed();
  }

  function demoHistory(symbol, range) {
    const instrument = catalog.get(symbol);
    if (!instrument) return [];
    if (range === '1D') return demoIntraday(instrument);

    const spans = { '1W': 5, '1M': 22, '3M': 65, '1Y': 52 };
    const count = spans[range];
    if (!count) return [];

    const wave = range === '1W' ? 0.019 : range === '1M' ? 0.038 : range === '3M' ? 0.062 : 0.13;
    const seed = instruments.indexOf(instrument) + 1;
    let time = initialTime;
    const points = [{ time: demoTime(demoStep), price: demoPrice(instrument, demoStep) }];

    for (let position = 1; position < count; position += 1) {
      time -= range === '1Y' ? 7 * day : day;
      while ([0, 6].includes(new Date(time).getUTCDay())) time -= day;
      const trend = wave * position / count * (seed % 3 === 0 ? 0.75 : -1);
      const varied = (Math.sin(position * 1.75 + seed) * 0.27 + Math.sin(position * 0.49 + seed) * 0.33) * wave;
      points.push({ time, price: rounding(instrument.price * (1 + trend + varied)) });
    }
    return points.reverse();
  }

  function localPage() {
    return typeof location === 'undefined' || location.protocol === 'file:';
  }

  async function request(path) {
    const response = await fetch(path, { cache: 'no-store', signal: AbortSignal.timeout(25000) });
    if (!response.ok) throw new Error('Market data is temporarily unavailable.');
    if (!response.headers.get('content-type')?.includes('application/json')) throw new Error('Connect to the Stock Tracker server.');
    return response.json();
  }

  async function quoteFeed(symbols = []) {
    if (localPage()) return demoFeed();
    const search = new URLSearchParams();
    for (const symbol of symbols) search.append('symbol', symbol);
    const result = await request('./api/quotes' + (symbols.length ? '?' + search : ''));
    if (result?.mode === 'live' && result.quotes) return result;
    throw new Error('Quotes unavailable.');
  }

  async function historyFeed(symbol, range) {
    if (localPage()) return { mode: 'demo', points: demoHistory(symbol, range) };
    const search = new URLSearchParams({ symbol, range });
    const result = await request('./api/history?' + search);
    if (result?.mode === 'live' && Array.isArray(result.points)) return result;
    throw new Error('Price history is temporarily unavailable.');
  }

  const directory = () => request('./api/symbols');
  const api = { stocks, indices, demoFeed, demoQuotes, advanceDemo, demoHistory, quoteFeed, historyFeed, directory };
  if (typeof module !== 'undefined' && module.exports) module.exports = api;
  else window.MarketData = api;
})();
