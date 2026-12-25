'use strict';

const fs = require('node:fs');
const path = require('node:path');
const base = path.resolve(__dirname, '../../outputs/stock-tracker');
const web = path.join(__dirname, 'web');
// Development only. Fixed-server builds run the native client without WebView assets.
const dest = path.resolve(__dirname, '../android-51/assets');
fs.mkdirSync(dest, { recursive: true });
const source = name => fs.readFileSync(path.join(base, name), 'utf8').replace(/^\uFEFF/, '');
const emit = (name, text) => fs.writeFileSync(path.join(dest, name), text);

const scripts = ['market-data.js', 'public-feed.js', 'gdf.js', 'android-feed.js', 'native-engine.js'];
for (const file of scripts.slice(2)) fs.copyFileSync(path.join(web, file), path.join(dest, file));
emit('engine.html', '<!doctype html><meta charset="utf-8">\n' +
  scripts.map(file => '<script src="' + file + '" defer></script>').join('\n'));

const marketData = source('market-data.js');
emit('market-data.js', marketData.slice(0, marketData.indexOf('  const instruments'))
  .replace(/, price: [0-9.]+, percent: -?[0-9.]+(?:, volume: [0-9]+)?/g, '')
  + '  window.MarketData = { stocks, indices };\n})();\n');
const backend = source('public-feed.cjs')
  .replace("require('./market-data.js')", 'window.MarketData')
  .replace('module.exports = { createPublicFeed };', 'window.createPublicFeed = createPublicFeed;')
  // Keep exchange-supplied bars and quote statistics for the native detail page.
  .replace('dates.set(time, { time, price: row.close })',
    'dates.set(time, { time, price: row.close, open: row.open, high: row.high, low: row.low, volume: row.volume, pe: row.pe, pb: row.pb, divYield: row.divYield })')
  .replace('function quote(instrument, { price,', 'function quote(instrument, { stats, price,')
  .replace('symbol: instrument.symbol, name: instrument.name, price, change,',
    '...stats, symbol: instrument.symbol, name: instrument.name, price, change,')
  .replace('price: item.lastTradedPrice,', `price: item.lastTradedPrice,
        stats: { fiftyTwoWeekHigh: positive(item.fiftyTwoWeekHigh), fiftyTwoWeekLow: positive(item.fiftyTwoWeekLow),
          perChange30d: Number.isFinite(item.perChange30d) ? item.perChange30d : null },`)
  .replace('Daily closes are unadjusted', 'Prices are unadjusted')
  .replaceAll('AbortSignal.timeout(6500)', 'AbortSignal.timeout(14000)');
emit('public-feed.js', '(() => {\n' + backend + '\n})();');
