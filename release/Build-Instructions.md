# TickerNest 5.0 Android packaging

The Android application ID is `app.stocktracker.india`. Version code 10 targets API 36 and supports API 26 and later. Run these commands in PowerShell 7 from the workspace root. The top-level README lists the JDK, build tools and bundletool paths.

## Choose a build

| Mode | Signed files in outputs | Purpose |
| --- | --- | --- |
| Default | `TickerNest-5.0.apk` and `TickerNest-5.0.aab` | Development testing with the original data adapters and logos |
| `-Staging` | `TickerNest-5.0-staging.apk` and `TickerNest-5.0-staging.aab` | Offline verification of the fixed-server package using a reserved, unreachable domain |
| `-Production -ConfigPath $config` | `TickerNest-5.0-production.apk` and `TickerNest-5.0-production.aab` | Publisher build with a fixed service, published privacy URL and publisher-supplied signing key |

All three modes share the application ID. Installing a second build on a test device replaces the previous one when the signer and version permit. Use a separate device or emulator for clean-install tests. The default and staging builds share the existing local test signer. When the test key and password files are both absent, the APK script generates a new test identity. A different identity cannot update the original installation.

## Run offline checks

```powershell
./work/android-src/test-build-profile.ps1
./work/android-src/build.ps1 -Staging
./work/android-src/bundle.ps1 -Staging
```

The first command uses disposable test files and requires no signing key. It checks invalid settings, resource generation and package exclusions. The staging app deliberately points to `feed.tickernest.invalid`. Verify that the screen identifies unavailable data, stored quotes from another origin stay hidden, and neither the app nor its background worker falls back to a personal or prototype feed. Settings should show the staging publisher. Staging cannot validate actual prices, support delivery or the public privacy page.

Run both packaging commands without flags for normal device testing. Let each command finish before starting the next one. Piping a running PowerShell build to `Select-Object -First` can interrupt the file copy.

## Configure a publisher build

Copy `production.example.json` to a private location outside the source and output trees. Keep the template blank. Use an existing PKCS12 upload key with the same password for the store and the selected key. Put the password in a separate private file. Use absolute file paths, escaping backslashes in JSON or using forward slashes.

| JSON field | Required value |
| --- | --- |
| `market_server` | The authorized HTTPS service base, without a trailing `/v1`. The app appends its own API paths. |
| `privacy_url` | A working public HTTPS link to the final privacy page |
| `publisher_name`, `support_email` | The actual publisher name and a monitored public support address |
| `keyStore`, `passwordFile`, `keyAlias` | Existing PKCS12 path, password file path and signing alias |
| `dataRightsConfirmed` | Set to JSON `true` after checking the publisher's actual data permissions, including display, charts, caches, background checks and widgets. |
| `artworkRightsConfirmed` | Set to JSON `true` after reviewing the name, artwork and store graphics. |
| `privacyPublished` | Set to JSON `true` after publishing and checking the final privacy page. |

The two URLs, publisher name and support email become public Android resources. Keep credentials out of all four values. Leave the corresponding defaults empty in `res/values/app.xml`. Only the hosted service uses a provider key. The packaging script checks input shape and local file presence. It cannot establish rights, verify the publisher's assertions, deliver test mail or confirm service availability.

```powershell
$config = Join-Path $HOME '.config/TickerNest/production.json'
./work/android-src/build.ps1 -Production -ConfigPath $config
./work/android-src/bundle.ps1 -Production -ConfigPath $config
```

Production signing requires explicit inputs. Both fixed-server builds exclude `company_*` images and all WebView assets. Build folders are `work/android-50`, `work/android-50-staging` and `work/android-50-production`. The APK step records the chosen settings and digests of the APK, manifest, resource archive and key file in the selected build folder. The bundle step checks this record, validates the signed App Bundle with bundletool and compares its DEX and assets to the APK. If any input changes, rerun both steps in order. Only use files from a completed build.

## Before distribution

Verify the configured service on a private test device. Exercise the directory, quotes, history, previews and any enabled news and calendar routes described in [the service README](../stock-backend/README.md). Verify the visible attribution, timing and delay labels against that service. Check the privacy and support links and confirm that the production screenshots use the correct artwork. Retain private signing material separately. Review the publisher checklist in `release/Play-Listing.md`. These scripts create local files only.
