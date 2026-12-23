# TickerNest 4.5 · Google Play release preparation

**Draft for review.** The listing below describes the Android stock tracker. Confirm all claims against the final signed build, its approved feeds and its supported countries before submission.

## English listing copy

### App name

TickerNest Stock Tracker

### Short description

Track Indian stocks with charts, watchlists, alerts and a home screen widget

### Full description

Check the stocks you follow from your Android home screen. Add the TickerNest widget to see your watchlist at a glance, then open a stock to explore its price history.

Search by company name or ticker. Tap the star to save a stock, organise favourites into separate lists and swipe between them. Choose the screen you want to see first when you open the app.

Compare two stocks over the dates they share. Inspect prices on a line chart and switch to candlesticks when your data source provides the full price range. View the last saved quotes when you lose your connection.

Set a price alert for a level you choose. Optional background checks request prices periodically. Android can delay these checks, and short price movements between checks can be missed.

Follow your phone’s appearance setting or choose a light or dark theme. Keep your lists on your device without a TickerNest account. To move them to another device, save a watchlist file to a folder or cloud drive you choose, then restore it on the new phone.

Market data may be delayed. Coverage, chart history and update frequency depend on the connected service. Check the displayed timestamps. TickerNest provides market information only. It offers no trading or investment advice.

### Release notes

Switch between tabs with a short slide and a moving highlight. Android’s reduced-motion setting keeps the switch instant. See when older quotes were recorded, review how background requests work and manage saved app data in Settings.

---

## Publisher checklist

**Keep this section out of the public description.** Suggested category is Finance. The current Android package is `app.stocktracker.india`, version name `4.5`, version code `9`, minimum API 26 and target API 36. Recheck the generated bundle and the current [target API policy](https://support.google.com/googleplay/android-developer/answer/11926878) at release.

### Rights and service readiness

- [ ] Confirm the publisher identity, product name and distribution territories. Keep records covering company logos, brand assets, index names and store imagery. Replace unapproved logos with initials in the app and screenshots. Retain the included font and icon licence notices.
- [ ] Obtain explicit rights for public mobile display, historical and delayed data, index coverage, caching, widgets, background checks and any server redistribution. The [prototype feed](https://www.nse.in/nse-mcp) is excluded from the publisher build. A personal provider key alone does not establish public display rights. Confirm coverage with the [provider or exchange](https://www.nse.in/static/market-data/real-time-data-subscription).
- [ ] Review every feed path, including fallback after disconnect, the directory, background jobs and external links. Remove any unauthorized route from the release build. Verify that market status, attribution and delay labels match the final provider.
- [ ] Deploy and monitor the authorized HTTPS service, following the backend README. Keep provider keys on the server. Use the private publisher configuration in `work/android-src/RELEASE.md` to supply the approved origin. Verify the phone can fetch real licensed data. Populate licensed news and calendar sources before advertising either feature. Check that a disconnected phone clearly identifies saved quotes.

### Privacy and safety

- [ ] Complete every highlighted field in `Privacy.html`. Verify the exact recipients, data handling and retention of the production server, proxy, publisher and external services. Remove draft labels. Publish the final page at a stable worldwide HTTPS URL without authentication. Set `privacy_url` in the private configuration, confirm the app opens it and enter the same URL in Play Console. See [Google’s privacy requirements](https://support.google.com/googleplay/android-developer/answer/10144311).
- [ ] Complete the [Data safety form](https://support.google.com/googleplay/android-developer/answer/10787469) from verified behavior across all distributed variants. Check IP and request metadata, ticker symbols, user-selected exports, feedback and diagnostics. Include hosting and provider logs in the review. Account-free use alone does not determine the disclosures.
- [ ] Test the opt-in background disclosure, notification permission denial, widget removal, post-restart checks, feedback preview and clearing the latest crash summary. Confirm diagnostics contain only code information and leave the app only through user-selected sharing. Confirm backup files contain only watchlist names and symbols.
- [ ] Complete the [Financial features declaration](https://support.google.com/googleplay/android-developer/answer/13849271) according to actual functionality. Review app access, content rating, target audience, ads and other [app content declarations](https://support.google.com/googleplay/android-developer/answer/9859455). Provide a working support address and reviewer instructions for any restricted features.

### Build, visuals and testing

- [ ] Verify [publisher eligibility](https://support.google.com/googleplay/android-developer/answer/6112435). A Play Console account owner must be at least 18. Confirm the correct account type and verification status.
- [ ] Produce a release [Android App Bundle](https://developer.android.com/guide/app-bundle/) and verify package identity, signing continuity, version code and installed upgrades. Secure the signing and upload keys separately. Exclude all credentials and test data from deliverables.
- [ ] Review the included 512 × 512 icon and 1024 × 500 feature graphic. Recapture the draft screenshots from a production build following [Play’s asset rules](https://support.google.com/googleplay/android-developer/answer/9866151). Suggested sequence is Markets, Watchlist, comparison chart, widget, and alert settings. Capture a clean test device without personal data. Show delay labels in price screens.
- [ ] Test fresh install, upgrade with saved lists, large text, dark mode, screen reader, device rotation and language selection. Check chart ranges, stale data, offline recovery, invalid backup files, notification opt-out, overnight operation and unavailable server responses. Record failures and fixes.
- [ ] Verify the account’s [closed test requirements](https://support.google.com/googleplay/android-developer/answer/14151465). Personal accounts created after 13 November 2023 need at least 12 opted-in testers for 14 continuous days before applying for production access. Keep test feedback and evidence of fixes. Review pre-launch reports, monitoring and a rollback plan before public rollout.
