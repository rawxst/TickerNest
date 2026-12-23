# Data handling review for the fixed-server build

Use this worksheet to reconcile the published privacy policy, app behavior and actual service logs. The publisher must provide the missing server and support details. Review every variant distributed through Play before completing the [Data safety form](https://support.google.com/googleplay/android-developer/answer/10787469).

| Flow | App behavior | Publisher verification |
| --- | --- | --- |
| Quotes and history | The HTTPS service receives requested symbols, periods and network metadata. Visible mini charts can trigger history requests. | Identify the host, proxy, provider and subprocessors, including IP address and request logging, retention, deletion and access controls. |
| Search and lists | Search text is matched locally. Six recent opened tickers, list names and preferences stay on the phone. Selecting or starring an item can request a symbol. | Check that operational logging does not inadvertently expose watchlist membership. |
| Alerts and widget | Targets are checked locally. Widgets or optional background checks can request symbols while the app is closed. Notifications and widget text can be visible to others. | Test OS permission denial and revocation, delayed checks and widget removal. Check background display rights and transport logs. |
| Offline data | The app can reuse the directory for 24 hours and saves up to 16 multi-day charts for seven days. Quotes retain their source and timestamps. Cached files can outlive their freshness period. | Confirm these uses and retention with the data provider. Verify erase and cache behavior on production devices. |
| Backup and links | Android’s file picker exports list names and symbols as plain JSON. Chosen storage services and external websites handle data independently. | Check the final destinations, backup text and disclosures. |
| Feedback | A user can share a message with version and API level. A local crash summary is optional and unchecked by default. No automatic crash upload, ads or analytics SDK is included. | Confirm recipient, support retention, deletion process and third-party email or ticket services. |

Settings → Erase app data clears the local app state after confirmation. The action cannot remove previously shared reports or user-exported files. No TickerNest account, broker connection, trading, payments or order placement is included.

Check the [privacy policy guidance](https://support.google.com/googleplay/android-developer/answer/10144311) and [Financial features declaration](https://support.google.com/googleplay/android-developer/answer/13849271). The publisher must classify the app’s actual functionality. This worksheet does not submit or certify any declaration.
