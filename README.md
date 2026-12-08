# SeekerShield — Native Android Pocket Token Radar & QR Guard for Solana Seeker

> Built for **Superteam × CoinGecko Long Tail Hackathon — Track 5: Seeker Mobile Apps**

**SeekerShield** is a pure native Android (**Kotlin + Jetpack Compose + Material 3**) security companion engineered specifically for **Solana Seeker** and mobile-first Solana traders. It combines live **CoinGecko Onchain API** market & DEX pool telemetry with independent **Solana Mainnet RPC** authority verification and mobile-native hardware workflows.

## Why Mobile-First (Only Makes Sense on a Phone)
1. **Scan Before You Buy (CameraX + Offline ZXing QR Decoder)**: Point your phone camera at any Solana Pay QR (`solana:<addr>?spl-token=<mint>&amount=...`), token mint QR, or DEX share link at an event or on another screen. Uses pure-Java ZXing with **zero Google Play Services dependency** so it runs cleanly on Seeker / AOSP devices, with haptic confirmation (`VibrationEffect`).
2. **Dual-Source Real-Time Verification**:
   - **CoinGecko Onchain API** (`pro-api.coingecko.com/api/v3/onchain/networks/solana/tokens/{mint}` when Analyst/Pro API key is configured in Settings, with seamless zero-key public fallback via CoinGecko / GeckoTerminal): live USD price, 24h change, DEX liquidity reserve, 24h volume, FDV, and top pool DEX.
   - **Direct Solana Mainnet RPC** (`getAccountInfo(jsonParsed)` + `getTokenLargestAccounts` with automatic multi-RPC failover): independently verifies `mintAuthority`, `freezeAuthority`, `SPL Token-2022` program ownership, and exact `BigDecimal` Top-10 holder concentration %.
3. **Pocket Push Alerts (`Android WorkManager` + `NotificationCompat`)**: Arm USD price-above, price-below, or liquidity-drop alerts on any Solana mint. Background WorkManager periodically queries CoinGecko and fires high-priority Android notifications with a **One-Tap Swap** action button.
4. **Solana Mobile Wallet Adapter (`solana-wallet://`) + High-Risk Swap Guard**: Detects installed MWA wallets (Seeker Seed Vault / Phantom / Solflare), triggers `solana-wallet://v1/associate/local` handshakes, and intercepts swaps on `ELEVATED` / `CRITICAL` risk tokens with an explicit confirmation modal before launching Jupiter Swap.

## Installable Release APK & Verification
- **Signed Installable APK**: Download `seekershield-v1.0.0.apk` from [GitHub Releases](https://github.com/z121245017-ai/seekershield/releases/latest) (built and unit-tested transparently via GitHub Actions).
- **Unit Test Suite**: `gradle testDebugUnitTest` verifies Solana Pay / URL / Base58 QR parsing, `TokenRiskEngine` scoring across safe vs. critical Token-2022/authority/liquidity profiles, CoinGecko Onchain JSON parsing, exact Solana RPC `BigDecimal` Top-10 concentration math, and alert cooldown logic.

## Build Locally
```bash
gradle testDebugUnitTest assembleDebug
```

## App Preview & Live Mainnet Verification (2026-12-08)

| Radar & Dual-Source Audit (JUP) | Offline CameraX QR Scanner & PYUSD Risk Guard |
| :---: | :---: |
| ![SeekerShield Radar](docs/screenshots/slide1_radar.png) | ![SeekerShield QR Scan](docs/screenshots/slide2_qr.png) |

| WorkManager Push Alerts & MWA Bridge | Engineering Architecture & CI Release |
| :---: | :---: |
| ![SeekerShield Alerts](docs/screenshots/slide3_alerts.png) | ![SeekerShield Architecture](docs/screenshots/slide4_arch.png) |

- **Demo Video (1080p MP4)**: Attached to [GitHub Release v1.0.0](https://github.com/z121245017-ai/seekershield/releases/tag/v1.0.0) (`demo_seekershield_1080p.mp4`).
