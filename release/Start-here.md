# TickerNest 4.5 release kit

The signed APK and AAB supplied alongside this kit are for device testing. The public release has not been deployed or submitted. Keep these test packages off the store. The fixed-server staging test intentionally uses an unavailable service.

## Publisher handoff

1. Confirm the publisher, signing identity, territories, and rights to the data, index names, product name and artwork. Check the [Google Play account requirements](https://support.google.com/googleplay/android-developer/answer/6112435). The publisher account owner must be at least 18.
2. Configure the licensed HTTPS market service using the source archive’s `work/stock-backend/README.md`. Confirm provider entitlements and quotas. Test actual directory, quotes, index coverage, history, previews, optional content and background checks from a phone. Keep the readiness probe private.
3. Complete the highlighted sections of `Privacy.html` using actual publisher and provider practices, remove all draft labels, and publish the reviewed policy at an accessible public URL. Check the support email and the links shown in the publisher build.
4. Follow `Build-Instructions.md` in the extracted source workspace. Keep the private configuration and signing files outside the project. The publisher build excludes the prototype web assets and company logos. Store keys separately. Check version-code availability and update continuity with the publisher's own signing setup.
5. Review `Play-Listing.md` and `Data-review.md`. Complete the applicable Play Console forms. The `Store` folder contains an original 512 × 512 PNG icon, a 1024 × 500 feature graphic and seven 1080 × 1920 phone captures for layout review. **Recapture phone screenshots from the approved publisher build.** The drafts show development data, logos and a test account’s local lists. The separate `Screenshots` folder documents QA cases, including deliberate service failures.
6. Run physical-device, accessibility, upgrade, notification and pre-launch checks. Some personal developer accounts need 12 testers continuously opted in for 14 days before requesting production access. Check [Google Play’s testing criteria](https://support.google.com/googleplay/android-developer/answer/14151465) for the actual account.
7. Use a staged rollout. Monitor Android vitals, service errors and provider quotas. Stop the rollout if sign-in-free access, quote identity, timestamps, saved-data labels or alert behavior regress. Prepare a higher-version-code fix signed through the same release process. Preserve the previous server version until rollback testing is complete.

## Reviewer walkthrough

The app requires no TickerNest login. Start on Markets, open a company, and select a chart period. Use Search and tap a heart to add a company. In Watchlist, remove a stock and tap Undo. In Alerts, decline notifications to retain in-app alerts. Settings includes privacy details, feedback, third-party licences and an app reset with a confirmation dialog.

## Rebuilding graphics

Run the following from the extracted source root using JDK 21. The curve is decorative and contains no price series.

```powershell
java -Djava.awt.headless=true release/StoreArt.java work/android-src/res/font/dm_sans.ttf release/Store
```
