# ES-DE Steam Scraper (Android)

An Android companion app for **ES-DE (EmulationStation Desktop Edition)** that scrapes Steam metadata and artwork for `.steam` shortcut files inside `ROMs/steam` (used by GameNative, GameHub, and Pluvia on Android).

## Features

- **ES-DE Path Auto-Detection:** Reads `ES-DE/settings/es_settings.xml` (and `custom_systems/es_systems.xml`) on internal storage or SD card to automatically find `ROMs/steam`, `gamelists/steam/gamelist.xml`, and `downloaded_media/steam/`, with manual override and folder picker in Settings.
- **Individual Toggles for Every Entry:**
  - Metadata (`gamelist.xml`: title, description, rating, release date, developer, publisher, genre, players)
  - Covers (`covers/` — Steam `library_capsule_2x`)
  - Logos / Marquees (`marquees/` — Steam transparent `logo_2x.png`)
  - Screenshots (`screenshots/` — Steam store screenshots)
  - Video Trailers (`videos/` — compact Steam `microtrailer.mp4`)
  - Fanart / Hero (`fanart/` — Steam `library_hero_2x`)
  - Titlescreens / Header (`titlescreens/` — Steam `header_2x`)
  - Miximages (`miximages/` — locally generated using a Kotlin port of ES-DE's MIT-licensed `MiximageGenerator`, automatically reading your `Miximage*` settings from `ES-DE/settings/es_settings.xml`)
  - Overwrite Existing & Preserve User Metadata (`favorite`, `playcount`, `lastplayed`, `hidden`, `<alternativeEmulator>`, etc.)
- **Per-Game Region Selector:** Set a default Steam region in Settings or tap the region chip on any game row to override its storefront country code & language (e.g., `US`, `JP`, `PL`, `DE`, `GB`, `KR`, or any 2-letter ISO code).
- **Per-Game Media Picker:** Tap **Media** (or a game's cover thumbnail) to browse all Steam screenshots and trailers in a visual picker and apply your favorite one—automatically regenerating that game's ES-DE miximage when picking a new screenshot.
- **Keyless Official Steam APIs:** Uses Valve's `IStoreBrowseService/GetItems/v1/` (batched keyless lookup) + `store.steampowered.com/api/appdetails` (official genres) + optional **SteamGridDB** fallback via user-supplied free API key.
- **Launchable from ES-DE:** Import `ES-DE Steam Scraper` in ES-DE via **Main Menu -> Utilities -> Import Android Apps** so you can launch it directly from ES-DE's `Android Apps` section.

## Building Locally

Requirements: **JDK 21** (or 17) and **Android SDK** (`platforms;android-35`, `build-tools;35.0.0`).

```bash
./gradlew testDebugUnitTest assembleDebug
```

The debug APK is generated at `app/build/outputs/apk/debug/app-debug.apk`.
