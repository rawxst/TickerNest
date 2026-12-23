# TickerNest 4.5 verification

The installable APK uses package `app.stocktracker.india`, version code 9, minimum API 26 and target API 36. The test signer matches the prior development builds. Both the development and isolated fixed-server APKs passed Android v2 and v3 signature and alignment checks. Both App Bundles passed JAR verification and bundletool validation. DEX files and all six development assets matched their corresponding APKs. Fixed-server archives contained no bundled web assets or company-logo resources.

## Navigation

On an Android 15 emulator at 720 × 1600, 280 dpi, two virtual CPUs and software graphics, two sets of ten alternating Watchlist and Markets taps rendered 16 frames per sample. On the final warmed run the median slowest frame was **18.5 ms** and the longest was **18.9 ms**. Measurements use IntendedVsync through FrameCompleted and an 850 ms sampling window. This measures rendering, not full touch latency. Earlier development runs under variable host load had isolated frames as long as 147.9 ms. A physical phone may behave differently.

The animation lasts 220 ms at normal system speed. Both directions were visually checked with slow motion, plus an immediate switch with Android animations disabled. The included Measure-Navigation.ps1 script and Navigation.csv contain the procedure and raw results. TickerNest 4.4 used instantaneous page swaps, which render fewer frames.

## Device checks

* Installed the upgrade over 4.4 in a dedicated Android 15 emulator. The six favourites and Wipro alert remained. Exercised the five tabs, light and dark themes, a comparison chart, scrolling, 1.3× text, rotation, the feedback preview, licence selection and widget disclosure. No feedback was sent.
* In airplane mode saved prices and the saved chart stayed labelled. Restoring connectivity reloaded the feed without a manual tap. Android's crash log showed no application crash during these checks.
* The fixed-server staging package used a deliberately unreachable reserved host. It showed an outage, retry action, text initials and fixed publisher settings. It did not display the prior public feed's saved prices.
* A disposable Android user verified fresh onboarding, notification denial and the destructive reset. The reset reopened first-run setup. The original test user's app data was preserved.

## Automated checks

31 StockBook checks passed, plus chart storage, alerts, preview validation, background grouping and hosted-response tests. All 22 backend and seven feed-adapter tests passed with simulated data. Build profile tests rejected 22 invalid configurations and checked resource generation and archive exclusions.

## Remaining checks

No licensed live provider or public server was configured. Hosting, store submission, final publisher signing, distribution permissions and a public privacy URL are pending. Test physical devices, screen reader behavior, background notification delivery, widget removal, long-running sessions and the working production service before release.
