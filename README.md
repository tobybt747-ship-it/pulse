# Pulse

A little heartbeat for your bookmarks. Paste a list of sites and each one becomes
a card with a status light, checked from your phone.

| light | meaning |
| --- | --- |
| 🟢 green | the page loaded normally |
| 🟡 yellow | a human is wanted — Cloudflare/CAPTCHA wall, sign-in, rate limit, 403 |
| 🔴 red | down — DNS, timeout, refused, TLS error, 404, 5xx |

Native Kotlin + Jetpack Compose, Material You (dynamic colour on Android 12+),
no accounts, no analytics, no server.

<p align="center">
  <img src="docs/list.png" width="31%" alt="Site cards" />
  <img src="docs/dark.png" width="31%" alt="Dark theme" />
  <img src="docs/empty.png" width="31%" alt="Empty state" />
</p>

## Install

```bash
adb install -r Pulse-1.1.apk
```

Or open the folder in Android Studio and hit Run. The APK lives at
`app/build/outputs/apk/release/app-release.apk` after a build.

## Build from the command line

Needs JDK 17+ and Android SDK 35:

```bash
JAVA_HOME=~/jdk-21 ANDROID_HOME=~/android-sdk \
  ~/gradle/gradle-9.8.2/bin/gradle :app:assembleRelease
```

AGP 9.5 uses its built-in Kotlin support, so there is no separate Kotlin plugin.

## Using it

- **Add sites** — one per line; bare domains get `https://` automatically and
  duplicates are ignored.
- **Tap a card** to open the site. **↻** checks one card, the top-bar arrow checks
  everything. **🗑** removes it, with undo.
- **Search** by domain or page title; the chips filter by status.
- **Tap the summary card** to collapse it to a single compact row — headline plus
  colour-coded counters — and tap again for the full sentence and status pills.
  Pulse remembers which you prefer.
- Sites are re-checked every five minutes while the app is open, and on launch
  when a result is more than ten minutes old.
- Each check uses a browser user-agent, follows redirects, reads at most ~300 KB
  and gives up after 12 seconds. Six checks run at a time.
- Favicons are best-effort (Google's icon service, DuckDuckGo as fallback) with a
  coloured monogram when they cannot be fetched.

A site behind a login can answer 200 with a sign-in page; Pulse reports what it
is actually served, not what you would see after logging in.

## Where things live

- `data/Site.kt` — model + URL normalising
- `data/SiteChecker.kt` — HTTP check and status classification
- `data/SiteStore.kt` — SharedPreferences persistence (one JSON blob)
- `PulseViewModel.kt` — state, concurrency (6 at a time), persistence
- `ui/` — Compose screen, cards, dialog, theme

Everything is stored in the app's private SharedPreferences; uninstalling clears
it. The only network traffic is to the sites you add and the favicon services.

## Signing

The release build is signed with the local debug keystore so it installs without
extra setup. For a Play Store release, generate your own keystore and replace
`signingConfig` in `app/build.gradle.kts`.

## License

MIT — see `LICENSE`.
