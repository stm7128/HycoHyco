# util

## Overview
Provides stateless Android platform utility helpers shared across application layers.

## Interface
- `NetworkHelper.kt:NetworkHelper` — Singleton utility object.
- `NetworkHelper.kt:NetworkHelper.isWifiConnected(context: Context): Boolean` — Queries `ConnectivityManager` and returns `true` when the active network supports `NetworkCapabilities.TRANSPORT_WIFI` or `NetworkCapabilities.TRANSPORT_ETHERNET`; returns `false` for cellular or disconnected states.

## Invariants
- Safely returns `false` when `ConnectivityManager`, `activeNetwork`, or `NetworkCapabilities` is unavailable rather than throwing.

## Side Effects
- Reads system `ConnectivityManager` service state (`ACCESS_NETWORK_STATE`).

## Verification
- Run: `./gradlew :app:assembleDebug`
