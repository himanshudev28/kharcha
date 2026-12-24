# Kharcha

A private expense tracker for India. Kharcha reads your bank SMS and UPI app notifications (GPay, PhonePe, Paytm, bank apps) on your phone and turns them into a monthly picture of your spending: no account, no cloud, no bank login.

- **Automatic:** debits and credits from bank SMS, plus payment-app notifications when an SMS never arrives.
- **Smart categories offline:** a tiny on-device classifier (≈200 KB) plus rules; you name a payee once and it sticks.
- **Insights:** where money goes, which app you paid with, UPI habits, balance trend, people you settle with, bills and subscriptions.
- **Private by design:** your messages and spending never leave the phone. The only time Kharcha goes online is to check this repo for app updates, and only if you turn that on.

## Install

1. Download the latest `Kharcha-*.apk` from [Releases](../../releases/latest) (Android 8.0+).
2. Open it and allow installing from your browser/file manager when asked.
3. Grant SMS access in the app. Turning on payment-app notification access is optional.

## Updates

Every push to `main` builds, tests and publishes a signed release. All releases share one signing key, so a new APK installs **over** the old one and **keeps your data**. Get updates either way:
- in the app: **Settings › App updates** (check now, or once a day automatically), or
- download the new APK from Releases and open it.

## Build

```sh
./gradlew :app:testDebugUnitTest :app:assembleRelease   # JDK 17
```

Fonts: Inter and Space Grotesk, under the SIL Open Font License (see `licenses/`).
