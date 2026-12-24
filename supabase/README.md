# Supabase SQL for multi-client vault

## PC path

PC connects with the **session pooler** URIs in `.env` (`DATABASE_URL` / `ALEMBIC_DATABASE_URL` for stocks, indexes, and vault; `MF_DATABASE_URL` / `ALEMBIC_MF_DATABASE_URL` for funds; port 5432). That is enough for Alembic, market sync, and PC vault IO. **Email Auth is not required.**

## Android path (setup input)

1. Run [android_readonly_role.sql](./android_readonly_role.sql) on the stock project (set a strong password). Re-run it on existing projects so vault RLS, the vault-user GUC, and `wealth_orbit_android_agent` are present.
2. Run [android_mf_readonly_role.sql](./android_mf_readonly_role.sql) on the MF project (set a strong password).
3. Create **Session** pooler connection strings for roles `wealth_orbit_android` and `wealth_orbit_android_mf`.
4. On Android **setup**, paste those URIs + `PORTFOLIO_ENCRYPTION_SECRET` + `VAULT_USER_ID`.

The Android stock role is **market SELECT-only**. It can `SELECT`/`INSERT`/`UPDATE` `public.portfolio_vault` for the vault user id set on the session (`app.vault_user_id`). The Android fund role is SELECT-only on the MF project. Learn agent queries `SET ROLE wealth_orbit_android_agent`, which has market SELECT only. Never give Android the `postgres` superuser pooler URLs.

## GitHub Actions market writer

1. Run [gha_market_writer.sql](./gha_market_writer.sql) (set a strong password).
2. Create a **Session** pooler URI for role `gha_market_writer`.
3. Store it as GitHub Actions secret `MARKET_DATABASE_URL` (see [docs/setup.md](../docs/setup.md)).

That role can write `market_data` only. It must not access `public.portfolio_vault`. Never put `PORTFOLIO_ENCRYPTION_SECRET` in Actions secrets.

The scheduled stock workflow refreshes indexes and seeded stocks and passes `--skip-funds`.

## GitHub Actions mutual-fund writer

1. Run [gha_mf_writer.sql](./gha_mf_writer.sql) on the MF project (set a strong password).
2. Create a **Session** pooler URI for role `gha_mf_writer`.
3. Store it as GitHub Actions secret `MARKET_MF_DATABASE_URL`.

Daily fund NAV refresh is [`.github/workflows/mf-data-refresh.yml`](../.github/workflows/mf-data-refresh.yml) at 21:00 IST.

## Optional: Auth + RLS

[rls_portfolio_vault.sql](./rls_portfolio_vault.sql) adds Auth policies and the same Android vault-user policies. [grants_market_reader.sql](./grants_market_reader.sql) is for a future anon-key/JWT client.
