# Supabase SQL for multi-client vault

## PC path

PC connects with the **session pooler** URI in `.env` (`DATABASE_URL` / `ALEMBIC_DATABASE_URL`, port 5432). That is enough for Alembic, market sync, and PC vault IO. **Email Auth is not required.**

## Android path (setup input)

1. Run [android_readonly_role.sql](./android_readonly_role.sql) (set a strong password). Re-run it on existing projects so vault RLS, the vault-user GUC, and `wealth_orbit_android_agent` are present.
2. Create a **Session** pooler connection string for role `wealth_orbit_android`.
3. On Android **setup**, paste that URI + `PORTFOLIO_ENCRYPTION_SECRET` + `VAULT_USER_ID`.

The Android role is **market SELECT-only**. It can `SELECT`/`INSERT`/`UPDATE` `public.portfolio_vault` for the vault user id set on the session (`app.vault_user_id`). Learn agent queries `SET ROLE wealth_orbit_android_agent`, which has market SELECT only. Never give Android the `postgres` superuser pooler URL.

## GitHub Actions market writer

1. Run [gha_market_writer.sql](./gha_market_writer.sql) (set a strong password).
2. Create a **Session** pooler URI for role `gha_market_writer`.
3. Store it as GitHub Actions secret `MARKET_DATABASE_URL` (see [docs/setup.md](../docs/setup.md)).

That role can write `market_data` only. It must not access `public.portfolio_vault`. Never put `PORTFOLIO_ENCRYPTION_SECRET` in Actions secrets.

The scheduled workflow refreshes indexes and seeded stocks and passes `--skip-funds`. Mutual-fund NAV is not written by CI; refresh funds from the PC if Android fund screens need newer NAVs.

## Optional: Auth + RLS

[rls_portfolio_vault.sql](./rls_portfolio_vault.sql) adds Auth policies and the same Android vault-user policies. [grants_market_reader.sql](./grants_market_reader.sql) is for a future anon-key/JWT client.
