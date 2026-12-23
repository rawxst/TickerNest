# TickerNest 5.0 verification

Development profile, app.stocktracker.india, version code 10. This is a test package signed with the existing local test certificate. The 4.5 store drafts and its release measurements are historical.

## Android 15 emulator

- The signed APK updated the existing 4.5 installation with the six saved tickers and Wipro alert intact. Screenshots in Screenshots/ show actual app states and historical prices. They are not current price references.
- Exercised the five destinations, switching back and forth, rapid taps, retained scroll position, both themes, the animated index selector, filtering, customisation, chart modes and search. Added ICICIBANK to favourites and removed it again. The removal offered Undo.
- Inspected a narrow screen with 130% text and tab changes with Android animator duration scale zero. The watchlist still responded immediately. Confirmed the two-page transition at normal scale with a mid-transition capture.
- Six alternating Markets and Watchlist taps on a 1080 by 2400 emulator with software graphics produced 124 rendered frames. Android gfxinfo reported 14 janky frames and a 29 ms median frame time. The emulator missed some deadlines. This is a small development sample, not a hardware performance guarantee. Test on physical phones before release.
- No crash log entries during the final emulator tests. The launcher, graphs, star and sheet motion are native. The preview is an Android screen recording.

## Build and automated checks

APK signing and alignment verification passed. Bundle validation matched its DEX and six assets with the APK. The local test suites passed for StockBook, history, alerts, quote grouping, preview validation, hosted data and build profiles. The Node test run passed 29 adapter and server tests with simulated responses.

## Scope

The app uses the existing data sources and delay indicators. The test APK does not supply a licensed real-time service. Physical devices, a live paid provider, production signing and Play submission were outside this redesign. Use the publisher checklist and the updated build instructions for release preparation.
