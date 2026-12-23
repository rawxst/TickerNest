# Stock Tracker market server

The phone can get prices and history from this read-only service. It uses the operator's Global Datafeeds REST subscription and optional publisher-supplied news and calendar files. It never reads the prototype's NSE MCP feed. The service has no built-in prices, accounts, orders, advertising, or device tracking.

**Deployment status**  
The bundled tests run against a simulated provider on the local computer. No live credentials, public host, domain, or redistribution agreement are included. An operator needs explicit rights to display the selected content to the intended app audience before exposing these routes. The server does not enforce per-user entitlements. Do not expose it publicly when a provider requires individual subscriber authorization.

## Local verification

Use an up-to-date Node.js 24 or 26 runtime. No package installation is needed. From this directory run

```sh
node --test test.cjs
node --env-file=config.example.env server.cjs
```

Open [the local health endpoint](http://127.0.0.1:8080/healthz). The example config starts a loopback listener and reports `marketConfigured: false`. [The readiness check](http://127.0.0.1:8080/readyz) and market requests return HTTP 503. News and events are empty until files are supplied. To stop the server, press Ctrl+C.

## Deployment checklist

1. Confirm mobile display, caching, exchange, instrument, and index rights with the provider. Include every intended use such as background price checks, widgets and offline snapshots. Independently confirm news and calendar rights. Keep operations and support contact information current.
2. Set environment variables from a secret manager or private local copy of `config.example.env`. Supply the assigned HTTPS REST root in `GDF_BASE_URL` and the subscription credential in `GDF_KEY`. Never ship this key to phones. Set `GDF_INDICES` to permitted symbols only, chosen from NIFTY, SENSEX, BANKNIFTY and NIFTYIT. Set `DELAY_LABEL` to match the agreement. Verify that the Android UI accurately identifies the provider, update times and delay.
3. Configure provider and client limits according to the contract and anticipated traffic. Start `node server.cjs` under an unprivileged supervised service on a private listener. If using a private env file, use `node --env-file=.env server.cjs`. The existing process environment takes precedence over the file.
4. Terminate HTTPS at a trusted reverse proxy. Expose only GET requests to the listed `/v1/` routes. Reserve both probe endpoints for internal monitoring. Limit request sizes and rates at the proxy as well. Block direct public access to the internal port. If the proxy always **overwrites** the X-Real-IP header with the connecting client address, put the proxy's exact socket IP in `TRUSTED_PROXY_IP`. Otherwise leave it empty and the Node service counts all requests from the proxy together.
5. Suppress query strings and request bodies in incoming and outgoing logs. Incoming queries can reveal a person's stock interests. The vendor REST request includes the credential in its query. Restrict outbound connections to the assigned vendor and disable automatic request capture in monitoring. Keep the operating system and runtime patched.
6. Test the operator's actual symbol coverage, vendor quotas, clock accuracy, historical candles, market open and close transitions, delay labels, and missing-data behavior in a private staging environment. Verify the staging phone can reach the HTTPS origin. Use the base URL **without** the `/v1` suffix for a client that appends the routes below.
7. Run a load test at expected peak traffic before rollout. Track aggregate latency, missing quote counts, service errors, and 429s. Monitor the two probes separately. Verify the timestamps and delay labels of authorized quotes, test both content feeds and make a rollback plan before rollout.

## Monitoring and rollout

Use `/healthz` to check whether the process responds. It makes zero vendor calls. Use `/readyz` to check whether the configured service can supply a directory containing real provider listings and at least one usable equity quote. The endpoint shares normal caches, checks a sample listed equity and returns an HTTP 200 body with `ok`, `marketConfigured` and `checkedAt` in Unix milliseconds. Successful probes can be reused for 30 seconds. An unavailable provider or missing configuration returns 503, `ok: false` and a short error code. The probe excludes prices, tickers, credentials and vendor diagnostics.

Readiness can consume one directory request and one quote request on a cold start. It counts against both applicable rate limits. Leave time for two vendor calls in the monitor's timeout. It does not check whether the market is open, whether prices match a contractual freshness guarantee, or whether optional news and calendar content are available. Monitor those conditions separately. Avoid restarting a healthy process in response to a vendor outage.

Before rotating instances, remove an instance from the proxy pool. SIGTERM and SIGINT stop the listener and allow active HTTP requests up to 15 seconds to finish. If readiness fails on the replacement, keep it out of rotation while restoring the previous tested server and configuration. Test the directory, quotes, daily history and preview routes with an authorized staging client before restoring traffic.

## API

The API serves JSON over GET. All times are Unix milliseconds. Percentages are percentage points. Each quote carries its own exchange time. The snapshot time is the newest available quote, which can be newer than some individual quotes. The poll interval is independent of the provider's actual data delay.

| Route | Result |
| --- | --- |
| `/healthz` | Process health and whether provider configuration was supplied |
| `/readyz` | Internal directory and sample quote probe. Returns 503 until usable |
| `/v1/directory` | Array of instrument records with symbol, name, exchange, sector and isIndex |
| `/v1/quotes` | Ten featured stocks and configured indices |
| `/v1/quotes?symbols=INFY,M%26M` | Snapshot of up to 100 requested tickers. URL-encode each symbol and separate them with commas |
| `/v1/history?symbol=INFY&range=1M` | Sorted, deduplicated `points` with time, price, close, open, high, low and volume |
| `/v1/previews?symbols=INFY,M%26M` | One object keyed by ticker with each successful ticker's full 1M history. Accepts up to 12 distinct tickers |
| `/v1/news?symbol=INFY` | Up to 100 published articles, newest first. Omit symbol for all |
| `/v1/events?symbol=INFY` | Up to 100 events from today's IST date onward, earliest first. Omit symbol for all |

Snapshots include `mode`, `feedType`, `provider`, `status`, `refreshMs`, `delayLabel`, `asOf`, `quotes` keyed by symbol, and `missingSymbols`. A missing quote, unknown market status, or null field must remain unavailable. Skip any alert evaluation for a missing or stale quote. Android background checks use polling, so they can miss price changes between checks. The service stores no alert targets, notification tokens or watchlists and has no push delivery worker.

History supports 1D with five-minute candles for the last reported session, 1W with up to five trading days, 1M with 22, 3M with 65, and 1Y with 52 weekly observations. Price is the close of the provider candle. Missing OHLC fields remain null. The app should keep the line view available when candle components are missing.

Send visible chart previews together. The server looks up the symbols once and shares the same cached results as the 1M detail chart. It omits failed, unknown and incomplete series with fewer than two points from a partial response. A request with no recognized tickers in a valid directory returns HTTP 404. If the directory is unavailable the server can still use known featured tickers. Other lookups return a service error until the directory recovers. Deploy this route and update any proxy allowlist before enabling batches on clients.

Errors use a short `error` code. HTTP 400 indicates invalid input, 404 an unavailable symbol or route, 405 a method other than GET, 429 a client limit, 502 missing or unusable market data, 503 missing configuration, service capacity or an unavailable content file, and 504 an expired provider or preview deadline. Respect the `Retry-After` header in seconds where supplied.

## News and events

The publisher's own import process must replace each configured file atomically with a UTF-8 JSON array, up to 2 MiB per file. Each entry must provide a plain-text title, source name, HTTPS link and timestamp. Use the instrument's uppercase ticker or omit the symbol for a market-wide entry. Keep private or subscriber-only URLs out of these files. This structure example is for testing only.

```json
[
  {
    "symbol": "EXAMPLE",
    "title": "Example company calendar entry",
    "source": "Example publisher",
    "url": "https://example.org/calendar",
    "time": 1893456000000
  }
]
```

## Limits and operations

Each server instance caches data in memory and merges concurrent requests for the same instrument. It groups uncached quotes by exchange in batches of up to 25, including index instruments. Each quote expires after 4.5 seconds, so overlapping watchlists fetch only missing or expired tickers. The server includes only requested tickers in each response.

The directory's symbol index and encoded response expire together after six hours. News and calendar files are sorted and indexed by ticker once per minute. Every request checks the current time against that index so newly published news and the new day in India take effect even before the next file refresh.

Market status expires after one minute, intraday history after 12 seconds and longer-range history after two minutes. A preview request counts as one client request. The vendor's history method takes one instrument, so 12 uncached previews can still use 12 history calls plus a directory refresh. Each request runs up to four history calls concurrently. Preview work starts only when fewer than eight of the twelve provider slots are occupied. This leaves room for quote and explicit detail requests during preview bursts.

The adapter rejects redirects, limits upstream response sizes and uses `PROVIDER_TIMEOUT_MS` per call, default and maximum 6,500 ms. `PREVIEW_TIMEOUT_MS` covers the entire group including directory lookup, default 12,000 ms and maximum 13,000 ms. At the deadline it stops dispatching more history requests and returns completed charts or HTTP 504 if none are ready. An in-flight shared request can finish for a detail screen. Keep the proxy timeout above the configured budget.

Failed upstream requests are held for three seconds. Local capacity rejections do not poison the shared history cache. Active requests stay shareable under cache pressure. Rates are process-local. Running extra instances multiplies the possible provider request count unless you coordinate a shared quota at the deployment layer.

The integration uses the provider's [REST reference](https://globaldatafeeds.in/global-datafeeds-apis/global-datafeeds-apis/rest-api-documentation/how-to-connect-using-rest-api/), [quote batches](https://globaldatafeeds.in/global-datafeeds-apis/global-datafeeds-apis/rest-api-documentation/function-getlastquotearray/), [symbol encoding](https://globaldatafeeds.in/global-datafeeds-apis/global-datafeeds-apis/rest-api-documentation/handling-special-characters/), [history](https://globaldatafeeds.in/global-datafeeds-apis/global-datafeeds-apis/rest-api-documentation/function-gethistory/) and [instrument directory](https://globaldatafeeds.in/global-datafeeds-apis/global-datafeeds-apis/rest-api-documentation/function-getinstruments/). Test provider-specific responses against the actual authorized subscription before release.
