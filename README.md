# Minimal Launcher

A distraction-free, high-contrast monochrome Android home launcher built with Kotlin and Jetpack Compose.

## Features

- **Essential Apps Only:** Text Messages, Maps, Phone, Calculator, Camera, Photos, Calendar, and Weather — each paired with matching utilitarian monochrome vector icons and clean intent resolution.
- **Top Contacts Widget & Speed Dial:** Pin main contacts right below the clock with dedicated 1-tap **Phone** and **Message** buttons (plus long-press **Text Messages** or **Phone** for up to 12 Speed Dial contacts, selectable via Android's contact picker or manual entry).
- **Live Environment Canada Weather:** Top-right weather widget pulling live conditions from Environment and Climate Change Canada (`api.weather.gc.ca`), with an automatic Open-Meteo GEM fallback, 5-minute freshness window, wake/network-reconnect refresh, and long-press manual refresh.
- **OpenDyslexic Typography:** Ships with bundled **OpenDyslexic** (`Regular` & `Bold`) alongside a clean Sans-Serif option and adjustable text sizing.
- **Deep Minimal Customization:** Tap **Customize** (or long-press the clock) to configure:
  - **Theme:** System, Light, or Dark (automatically syncs the Home screen wallpaper to prevent gesture-navigation wallpaper flashes)
  - **Clock:** System / 12h / 24h, Compact / Normal / Large size, live rolling seconds, AM/PM label, Short / Numeric / Hidden date, and tap-to-open Clock/Alarms
  - **Layout & Style:** Boxed / Plain / Text-Only icons, Compact / Normal / Airy row spacing, hairline dividers, row arrows, haptics, and reduced motion
  - **Widgets & Apps:** Toggle Weather/Contacts widgets, choose 2 / 3 / 5 displayed contacts, °C / °F, and show, hide, or reorder home screen apps
- **Optimized Release Build:** Full R8 code minification, resource shrinking, and ART baseline profile (~2.5 MB release APK including bundled OpenDyslexic fonts).

## Download & Install

1. Download the latest `MinimalLauncher-v*.apk` from [Releases](https://github.com/melissadcook/MinimalLauncher/releases).
2. Open the APK on an Android 10+ (API 29+) phone and allow installation from your browser/files app if prompted.
3. Open **Minimal Launcher** and accept the prompt to set it as your default Home app.

## Building from Source

Requires JDK 17+ (or Android Studio's bundled JBR) and Android SDK 37 (`compileSdk = 37`, `minSdk = 29`).

```bash
# Run unit tests
./gradlew testDebugUnitTest

# Build R8-optimized release APK
./gradlew assembleRelease
```

By default, local release builds fall back to the local Android debug signing key so personal builds install in-place. To sign with a custom release keystore, add a gitignored `keystore.properties` file in the project root:

```properties
storeFile=/path/to/release.jks
storePassword=...
keyAlias=...
keyPassword=...
```
