<div align="center">

# ₹ Kharcha

**Private, offline expense tracker for India — reads bank SMS & UPI notifications right on your phone.**

No account. No cloud. No bank login.

[![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-3DDC84?style=for-the-badge&logo=android&logoColor=black)](#install)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.x-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)](https://kotlinlang.org/)
[![Privacy](https://img.shields.io/badge/Privacy-100%25_Offline-2EA44F?style=for-the-badge)](#privacy-by-design)
[![Latest Release](https://img.shields.io/github/v/release/himanshudev28/kharcha?style=for-the-badge&label=Download_APK&color=F97316)](https://github.com/himanshudev28/kharcha/releases/latest)

[Website](https://himanshudev28.github.io/kharcha/) · [Features](#features) · [How It Works](#how-it-works) · [Install](#install) · [Updates](#updates) · [Build](#build)

<br>

<img src="docs/banner.jpg" width="840" alt="Kharcha — Private Offline Expense Tracker">

</div>

---

## Features

| Pillar | What Kharcha does |
| :--- | :--- |
| **Automatic Capture** | Parses debits & credits from bank SMS plus payment-app notifications (GPay, PhonePe, Paytm, bank apps) when an SMS never arrives |
| **Offline Smart Categories** | Tiny on-device classifier (≈200 KB) paired with rules — name a payee once and it sticks |
| **Rich Monthly Insights** | Where money goes, app-by-app spend, UPI habits, balance trend, people you settle with, bills & subscriptions |
| **Private by Design** | Messages and spending never leave your phone; the only optional network call checks this repo for app updates |

## How It Works

```mermaid
flowchart LR
    SMS["Bank SMS & UPI Notifications"] --> P["On-Device Parser"]
    P --> C["Tiny Classifier (~200 KB) + Payee Rules"]
    C --> DB["Local Phone Storage"]
    DB --> INS["Monthly Insights, Trends & Bills"]
```

## Install

1. Download the latest `Kharcha-*.apk` from **[Releases](https://github.com/himanshudev28/kharcha/releases/latest)** (Android 8.0+).
2. Open the APK and allow installing from your browser or file manager when prompted.
3. Grant **SMS** access inside the app. Turning on payment-app **Notification access** is optional.

<details>
<summary><b>Auto-updates & release signing</b></summary>

Every push to `main` builds, tests, and publishes a signed release. All releases share one signing key, so new APKs install **over** the previous version and **keep your data**.

- **In the app:** **Settings › App updates** (check now, or once a day automatically)
- **Manually:** Download the latest APK from [Releases](https://github.com/himanshudev28/kharcha/releases/latest) and open it

</details>

<details>
<summary><b>Build from source</b></summary>

Requires **JDK 17**:

```bash
git clone https://github.com/himanshudev28/kharcha.git
cd kharcha
./gradlew :app:testDebugUnitTest :app:assembleRelease
```

Fonts: **Inter** and **Space Grotesk**, under the SIL Open Font License (see `licenses/`).

</details>

---

<div align="center">

Built by **[Himanshu Singh](https://github.com/himanshudev28)** · Privacy-first & offline for India

</div>
