# TickerNest

A native Android app for tracking Indian equities and indices. Search companies, follow multiple watchlists, inspect price history, and set price alerts. The interface supports English, Hindi, and Marathi.

[Download the Android test APK](https://github.com/rawxst/TickerNest/releases/download/v5.1.0/TickerNest-5.1.apk) · [Watch the preview](https://github.com/rawxst/TickerNest/releases/download/v5.1.0/TickerNest-5.1-Preview.mp4) · [Build instructions](work/android-src/RELEASE.md)

<p>
  <img src="release/Screenshots/Markets.png" width="23%" alt="Market index and stocks" />
  <img src="release/Screenshots/Watchlist.png" width="23%" alt="Watchlist with price changes" />
  <img src="release/Screenshots/Explore.png" width="23%" alt="Sector heatmap" />
  <img src="release/Screenshots/Candles.png" width="23%" alt="Candlestick chart" />
</p>

Screenshots show historical data. The development build uses delayed market data. A licensed real-time feed is separate.

- [Android source](work/android-src) and [shared market data adapters](outputs/stock-tracker)
- [Optional quote server](work/stock-backend)
- [Test results and known limitations](release/Verification-5.1.md)


Development build of the native Android stock tracker, version code 11, package `app.stocktracker.india`. This build installs over 5.0 when signed with the same key. The archive excludes credentials and signing keys.

## Changes in 5.1

- Tap a heart to save a stock. It fills from below and drains when you remove the stock. Your existing favourites carry over.
- In Watchlist, tap the three dots to open the menu from the button. Hold a row in Custom order with All selected to tilt and move it.
- Choose Delete on a watchlist or tap an alert's trash button. Hold the red control for about a second to confirm. Lift early or slide off to cancel. Keyboard and accessibility activation opens a conventional confirmation.
- Pull down at the top of Markets or Watchlist to stretch the list and refresh prices. The refresh button becomes a progress ring. Placeholders give way to available quotes and mini charts as they arrive.
- Search expands from the toolbar. Selections glide across filters and chart periods. Customize Markets switches compress briefly as they change.

## Changes in 5.0

- The five main screens share a graphite and amber palette, a light alternative, consistent text weights and grouped controls. Native drawing code animates the three bars on launch.
- Tabs slide together over 310 ms. The indicator, selected icon and pages use one clock. Reversing a switch takes it back from its current position. The outgoing screen stops handling taps and accessibility focus. Android's animator scale controls these effects.
- Markets keeps the same list when filtering. The index selector and chart controls move without resizing their touch targets. Chart reveals use actual historical prices.
- The watchlist bar shows the relative counts of rising, unchanged and falling stocks among available quotes, excluding missing or stale results. Search, favourites, alert editing, stock details, settings and the home widget follow the updated design.
- See [5.0 verification](release/Verification-5.0.md) for test scope and limitations. Earlier release notes below document the history of the project.

## Changes in 4.5

* All five bottom tabs retain their screens. A 220 ms slide and fade follows the tapped direction and the selection indicator moves between icons. Rapid taps redirect it immediately. Turning off Android animations skips the effect.
* Older snapshots show their timestamp in the header. When a validated network returns, the foreground app retries an unavailable feed. Offline charts and prices remain labelled.
* Settings includes local data reset, feedback with explicit crash-summary opt-in, a widget disclosure and font and icon licence notices. New settings text is available in English, Hindi and Marathi.
* The ordinary APK is a development update. The separate publisher profile uses a fixed HTTPS server, omits direct-feed web assets and company artwork, and requires publisher inputs. See [release instructions](work/android-src/RELEASE.md) and the [publisher checklist](release/Start-here.md).
* Hosted quotes and histories have additional identity and timestamp validation. The service adds readiness probing, request deadlines, retry guidance and a graceful shutdown. Simulated provider checks are described in [verification](release/Verification.md).

## Changes in 4.4

* The app sends up to 12 visible mini charts in a single batch after scrolling settles. The public adapter shares one-month history with detail charts and reserves corporate-action requests for full charts. The optional server adds `GET /v1/previews?symbols=INFY,ITC`. Update the service and allow this route through the proxy when using a hosted feed. An older server can still serve detail charts but will leave mini charts blank.
* NSE equity requests share a prefix lookup when several requested tickers start with the same character. Only matching equity rows with valid prices and timestamps qualify. Individual calls fill gaps. The optional provider groups quotes by exchange in batches of 25. External history requests still require one symbol at a time, with shared results and bounded preview concurrency.
* Search uses indexes for tickers, company names and aliases. A background thread builds each replacement directory before the app swaps it in. Watchlists extract a price or daily movement once per row for each sort. The service indexes news and events by ticker and time.
* Validated company directories can be reused for 24 hours. The configured service has its own origin-specific cache. News and events share a bounded in-memory cache. New prices still come from the selected feed. Stored prices and charts carry saved labels until refreshed. Stored values cannot fire price alerts.
* Company artwork and icons load on visibility. Star changes, removals and Undo apply locally before any price lookup. There is no account or remote write queue for lists or alerts.
* Release tests and emulator timing measurements are in `release/Verification.md`.

## Changes in 4.3

* On Markets, tap the sliders beside Refresh to open Customize Markets. The same controls are under Settings. Choose your opening index, show or hide the index card, and pick featured stocks or your active watchlist. Apply changes to save. Restore defaults resets the selections in the editor before you apply.
* Markets and Watchlist now show small charts of daily closing prices over one month. The chart colour reflects change between the first and last close. The separate percentage beside the price shows one-day change. The two can have opposite signs. Closes may be unadjusted for corporate actions.
* Previews load for visible symbols after prices arrive. The app keeps at most 64 previews in memory and refreshes them after 15 minutes. Missing data leaves a blank chart. This feature is off on an offline start, on a personal subscription connection and when width or text size leaves too little room for prices. Turn off Mini charts to avoid these requests.
* Choose Compact rows to fit more stocks on screen. In compact mode each row shows the ticker symbol in place of the full name. Tap any row to see the company and full chart.
* Recent searches stores up to six symbols you opened from search on this phone. Search terms, alert-picker selections and direct taps on the Markets list are excluded. Tap Clear in Search to remove the list. Ticker history stays out of your watchlist backup.
* After building, run `./work/preview43-tests/test.ps1` with the same JSON library as the other tests. The checks exercise preview validation using the compiled Android code.

## Changes in 4.2

* Until 4.5, tabs switched without animation. Visited tabs retain their list positions and controls. Tap the selected tab again to scroll to the top. Android may reclaim hidden tabs under memory pressure.
* The app prepares Watchlist while idle after opening Markets. Updates to prices, alerts, starred stocks, lists, filters, appearance and language still appear on the relevant tabs.
* See release/Verification.md for timing measurements and test limitations.

## Changes in 4.1

* In Watchlist, tap the green or red count to see rising or falling stocks. Tap All to reset. The counts exclude flat, missing and individually flagged last-known quotes. If the whole feed is offline the banner dates the saved prices.
* Tap Custom to sort by company name, daily percentage change or price. The sort applies across lists and persists after restart. Price sorting puts indices after stocks so it keeps points separate from rupees. To move rows by hand, choose Custom order. Sorting and filtering leave your widget picks and backup order intact.
* In Alerts, edit the price or direction, pause and resume an alert, or re-arm an alert after it triggers. A paused alert stays paused after editing. An active alert waits for a quote timestamp later than the time it was saved or resumed. Delayed data and a device clock ahead of the exchange can postpone an alert.
* Tap a widget row to open a saved stock. Tap the widget heading to open your list. A Saved label identifies undated or old widget prices.
* Recent multi-day charts from the default or configured server feed are available offline with a saved timestamp. The cache keeps up to 16 symbol and range combinations. Each is usable for seven days. A new range needs a connection. Intraday charts and direct personal subscription sessions are excluded. Choose Settings → Clear saved charts to remove them. Clearing leaves alerts and lists intact.

## Using the app

* Open Watchlist and tap the name to create or select a list. Swipe horizontally to switch lists. In Custom order with All selected, hold a row and drag it to change order. The heart always acts on the selected list. The menu lets you rename a list, remove it when multiple lists exist, or request a home screen widget.
* The widget follows the first three symbols of the active list. Launchers can require manual installation from their Widgets panel. The time on the widget refers to the oldest available displayed quote.
* Open a stock and choose Candles or Compare. Candles require complete open, high, low and close values. The free intraday view shows the opening price and snapshots collected during the session. Comparison normalises both series to their first shared observation. Historical closes may be unadjusted for corporate actions.
* Explore covers the ten featured stocks or the current watchlist. The news and calendar panels can show licensed server items. The device-only version offers a price recap, exchange links and remaining holidays from the [NSE 2026 circular](https://archives.nseindia.com/content/circulars/CMTR71775.pdf). Update the dates for later years.
* Settings includes theme, language, start screen, tutorial and a system file picker. Export and restore are manual. Cloud access depends on the device's installed storage providers. A backup contains watchlist names and symbols in plain JSON. Restoring combines lists by name and retains existing entries. Quotes, alerts, keys and device settings are excluded.
* The privacy and feedback screens explain local diagnostics and optional sharing. English, Hindi and Marathi cover the main UI. Some explanatory text, financial terms, errors and provider content remain in English.
* In Alerts, allow phone notifications and enable background checks. Android schedules checks at roughly 15-minute intervals and can postpone them. The job only runs for active alerts or a widget. It may miss crossings between checks. A force-stopped app must be reopened. A session-only subscription key is never passed into a background task. Without a configured server the device uses NSE for supported symbols. The prototype cannot provide SENSEX background alerts without licensed server coverage.

## Rebuilding on Windows

The build uses PowerShell 7, Node 24 or 26, JDK 21, Android platform 36 and Build Tools 36.0.0. Place the JDK under `work/jdk21/<jdk-folder>/bin`, the SDK under `work/android-sdk` and Node at `outputs/stock-tracker/runtime/node.exe`, or adjust tool paths in both PowerShell scripts. Download Google's [bundletool](https://github.com/google/bundletool/releases/tag/1.18.3) all-in-one JAR into `work/bundletool.jar`. Neither SDKs nor tool executables are included.

From the extracted directory run `./work/android-src/build.ps1`, then `./work/android-src/bundle.ps1`. The first script creates a new local signer if none exists. A newly generated signer cannot update the original installation. Preserve the original signer separately and securely for updates. The shared files under `outputs/stock-tracker` provide the instrument directory and JS data adapters. The bundle script strips sample quotes when building the Android app. The Android UI is implemented in Java. The embedded WebView runs the data adapter and migration code.

## Checks

For the stock list and quote-cache tests, place [org.json 20250517](https://repo.maven.apache.org/maven2/org/json/json/20250517/json-20250517.jar) in `work/four-tests/json.jar` and run `./work/four-tests/test.ps1` with the JDK layout above. The tests run the app's actual StockBook class with an in-memory replacement for Android preferences and simple UI stubs. The server tests in `work/stock-backend/test.cjs` exercise local HTTP endpoints with simulated vendor data. They do not test live licensed-provider access.

After building, run `./work/history41-tests/test.ps1` and `./work/alerts41-tests/test.ps1` with the same JSON library. The cache tests use an in-memory replacement for Android storage. The alert tests load the compiled alert model. Run `node --test work/stock-backend/test.cjs work/feed44-tests/test.cjs` to check the server and phone adapters using simulated provider responses.

The captures in `release/Screenshots` document emulator tests of 5.0 and 5.1. The store graphics, release checklist and previous verification report in `release/` are historical drafts from 4.5. See `release/Verification-5.1.md` for the current tests. They include historical prices and the prototype's company logos. Verify data and artwork rights and recapture from the final approved build before submitting store materials.

## Production preparation

Review `release/Play-Listing.md` and `release/Privacy.html` before any public release. Verify the working name, artwork and provider permissions. These are draft materials. The app bundle is for testing. Public distribution, commercial rights, content feeds and storefront approval are outstanding.

The service and local tests live in `work/stock-backend`. Read its README. Configure the licensed provider and approved directory on a private server, supply news and events from approved sources, and terminate TLS at a trusted proxy. Do not put a vendor credential in the APK. Use the external configuration documented in `work/android-src/RELEASE.md` for production. The default test APK uses delayed public data. No live licensed deployment, public distribution or store approval is included.
