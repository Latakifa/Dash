# Dash

Boda boda (motorcycle taxi) ride-hailing for Kenya. This repo will hold the customer app,
the rider app and the backend; only the **customer Android app** exists so far (no backend yet).

## Commands
- Build + checks (run before every commit): `./gradlew assembleDebug lint test`
- One module's tests: `./gradlew :feature:auth:testDebugUnitTest`
- Release build (R8): `./gradlew :app:assembleRelease`

## Stack
Kotlin, Jetpack Compose (Material 3), MVVM, Hilt (KSP), Coroutines/Flow, Retrofit + OkHttp,
Room, DataStore (+ Tink), type-safe Navigation Compose. minSdk 24, compile/target SDK 37.
AGP 9 with built-in Kotlin: do **not** apply `org.jetbrains.kotlin.android`.
Versions live only in `gradle/libs.versions.toml`; shared setup lives in `build-logic/` convention
plugins (`dash.android.application|library|compose|feature`, `dash.hilt`).

## Module map
| Module | Purpose |
|---|---|
| `:app` | Activity, NavHost, Hilt wiring; the only module that sees `:maps:osm` |
| `:core:model` | Plain data types (`GeoPoint`, `Place`, `Route`, ...) |
| `:core:designsystem` | Dash theme, colours, shared components |
| `:core:data` | Repositories, Room, DataStore, Tink-encrypted tokens |
| `:core:network` | Retrofit/OkHttp setup |
| `:core:maps` | Map **interfaces only**: `DashMap`, `PlaceSearch`, `Geocoder`, `RouteService` |
| `:maps:osm` | MapLibre Native implementation of `:core:maps` |
| `:feature:auth` | Phone (+254) sign-in and OTP |
| `:feature:home` | Map home screen, location permission, "Where to?" |
| `:feature:booking` | Destination search, choose ride |

## Map-interface rule (strict)
- Features use only `:core:maps` interfaces and our own types. Never import MapLibre (or any map SDK)
  outside `:maps:osm`, and never depend on `:maps:*` from a feature or core module.
- Never use `tile.openstreetmap.org` or public Nominatim. The style URL and key come from
  `local.properties` (`MAPLIBRE_STYLE_URL`, `MAPLIBRE_API_KEY`; a `{key}` in the URL is replaced
  by the key). HTTPS only; blank falls back to a tile-less style.
- Always show OSM attribution on the map.

## Security rules
- No secrets in the repo. They go in `local.properties` only (gitignored).
- HTTPS only (`app/src/main/res/xml/network_security_config.xml`).
- Auth tokens are stored in DataStore, encrypted with Tink (Android Keystore master key).

## Target users
Low-end phones on 2G/3G: keep APK small, cache aggressively, avoid heavy animations,
keep Compose state stable, and handle slow or failed requests gracefully.

## Design
Brand assets are in `design/` (`dash-mark.svg`, `dash-mark-mono.svg`, `png/`).
Colours: primary #0E9F6E, gradient #62E3A2 → #0E9F6E, dark #0B2B1E, light bg #F3F9F5.
