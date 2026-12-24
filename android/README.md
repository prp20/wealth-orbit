# Wealth Orbit Android

Lightweight Kotlin + Jetpack Compose client (`minSdk = 24`).

## What this app does

- Setup: paste a **restricted stock pooler URL**, a **restricted fund pooler URL**, encryption secret, `VAULT_USER_ID`, optional Groq key
- Home, Explore, Portfolio, Spend, Watchlist, and Learn tabs
- Portfolio: decrypt the vault document on device; Excel holdings imported on the phone stay visible beside vault holdings
- Phone trades write encrypted vault snapshots with optimistic versioning; PC pull/push must stay in sync
- Spend: on-device Axio import and SMS review; confirmed investment SMS stay pending until instrument, quantity, and price are filled, then write the vault first
- Market: read-only stock, fund, index, history, fundamentals, technicals, and screener SELECTs
- Local watchlist plus a small cache of the last successful screens for offline viewing
- Learn: bundled glossary and optional Groq chat. Asking about your data sends decrypted portfolio context to Groq.

## What this app does **not** do

- Bulk OHLC sync or on-device LLM
- Vault reset / DELETE on `portfolio_vault` (PC only)
- Embed the PC `DATABASE_URL`, `MF_DATABASE_URL`, or service-role keys

## Build

```bash
export ANDROID_HOME="${ANDROID_HOME:-$HOME/Android/Sdk}"
cd android
./gradlew :app:assembleDebug
```

Install the APK from `app/build/outputs/apk/debug/`.

Unit tests:

```bash
./gradlew :app:testDebugUnitTest
```

## Secrets

Store only in EncryptedSharedPreferences after setup — never commit pooler passwords, encryption secrets, or Groq keys.

Spend, SMS bodies, and Excel holdings stay in app-private files on the phone.

### Transfer from PC without retyping

1. Put `ANDROID_DATABASE_URL` (restricted stock pooler), `ANDROID_MF_DATABASE_URL` (restricted fund pooler), `PORTFOLIO_ENCRYPTION_SECRET`, and `VAULT_USER_ID` in repo `.env`.
2. Export a one-time file (gitignored):
   ```bash
   uv run python portfolio-service/scripts/export_android_setup.py
   ```
3. Copy `wealth-orbit-android-setup.json` to the phone (USB, Nearby Share, Drive).
4. In the app: **Setup → Import setup file** → pick the JSON → **Save & continue**.
5. Delete the JSON from phone and PC after import.

## Note on Postgres drivers

Use `org.postgresql:postgresql:42.2.9` (dexes on `minSdk 24`, no `ManagementFactory`).
Avoid 42.2.14+ (crashes on Android via `ManagementFactory`) and 42.7+ (needs API 26).
Android also needs a tiny `javax.security.sasl.SaslException` stub for Supabase SCRAM auth.
