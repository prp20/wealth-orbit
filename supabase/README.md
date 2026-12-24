# Supabase SQL for multi-client vault

## PC path

PC connects with the **session pooler** URI in `.env` (`DATABASE_URL` / `ALEMBIC_DATABASE_URL`, port 5432). That is enough for Alembic, market sync, and PC vault IO. **Email Auth is not required.**

## Android path (setup input)

1. Run [android_readonly_role.sql](./android_readonly_role.sql) (set a strong password).
2. Create a **Session** pooler connection string for role `wealth_orbit_android`.
3. On Android **setup**, paste that URI + `PORTFOLIO_ENCRYPTION_SECRET` + `VAULT_USER_ID`.

The Android role is **market SELECT-only**. Uncomment vault `INSERT`/`UPDATE` in the SQL only if you want phone portfolio edits. Never give Android the `postgres` superuser pooler URL.

## GitHub Actions market writer

1. Run [gha_market_writer.sql](./gha_market_writer.sql) (set a strong password).
2. Create a **Session** pooler URI for role `gha_market_writer`.
3. Store it as GitHub Actions secret `MARKET_DATABASE_URL` (see [docs/setup.md](../docs/setup.md)).

That role can write `market_data` only. It must not access `public.portfolio_vault`. Never put `PORTFOLIO_ENCRYPTION_SECRET` in Actions secrets.

## GitHub Actions mutual-fund writer

1. Run [gha_mf_writer.sql](./gha_mf_writer.sql) on the MF project (set a strong password).
2. Create a **Session** pooler URI for role `gha_mf_writer`.
3. Store it as GitHub Actions secret `MARKET_MF_DATABASE_URL`.

Daily fund NAV refresh is [`.github/workflows/mf-data-refresh.yml`](../.github/workflows/mf-data-refresh.yml) at 21:00 IST.

## Optional: Auth + RLS

[rls_portfolio_vault.sql](./rls_portfolio_vault.sql) and [grants_market_reader.sql](./grants_market_reader.sql) are for a future anon-key/JWT client. Not required when Android uses a restricted pooler URL.
