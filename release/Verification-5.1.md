# TickerNest 5.1 verification

Version code 11, package `app.stocktracker.india`. This is a development build using the existing test certificate. The APK and bundle target API 36 and support API 26 or later.

## Android 15 emulator

Installed over 5.0. Six saved favourites and an existing Wipro alert persisted. Temporary test lists were removed after testing.

| Interaction | Check |
| --- | --- |
| Toggle squash | Changed Compact rows in Customize Markets, observed compression and cancelled the sheet without saving. |
| Hold to delete | Released after 760 ms and verified the temporary list remained. Held for 1.4 s and verified removal. Repeated a short tap and a complete hold with animator scale zero. Opened and cancelled the alert deletion prompt. |
| Gliding tab | Switched from monthly to weekly history, checked the selection in flight and the displayed period. |
| Menu from the button | Opened the watchlist menu at its three-dot anchor and used New watchlist and Delete. |
| Skeleton handoff | Scrolled to previously unseen stocks. Mini charts populated as histories became available. Cold loads and timing depend on network and cache state. |
| Button to progress | Checked the refresh glyph changing to an amber ring during an update and returning to its resting state. |
| Search unroll | Captured the expanding field and searched for ICICI. |
| Drag tilt | Moved a row down and back up in a temporary list. Checked tilt and final order. |
| Elastic pull | Pulled from the top of Watchlist, checked displacement and return, then verified normal scrolling. |
| Liquid heart | Captured a partial fill on ICICI Bank, confirmed the filled state and removed that temporary favourite. |

Slower Android animation settings helped inspect individual frames. The release preview runs at the normal animation setting. No crash log entries were observed. The emulator does not establish physical-device frame rates or haptic quality. TalkBack and hardware keyboard confirmation still need manual testing.

## Build checks

APK signing and alignment checks passed. Bundle validation matched the DEX and all six development assets to the APK. StockBook, alerts, history cache, previews, background quote grouping, hosted data and build-profile checks passed. The Node server and feed test suite passed all 29 tests.

## Distribution

The development data source can be delayed. The previous provider, publisher, artwork and privacy review requirements still apply. This private release does not include a licensed live deployment or Play submission.
