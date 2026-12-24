# Set up Wealth Orbit

The setup script takes a fresh clone to a running app. It installs the Python tools, writes `.env`, applies the Postgres schema, creates the local portfolio file, and builds the React UI.

**Handbook:** [README.md](README.md) · Quick checklist: [getting-started.md](getting-started.md) · Architecture: [architecture.md](architecture.md)

## What you need

- A Postgres database that already exists. Supabase is a fine choice. The script does not create a cloud database.
- macOS, Linux, or Windows.
- Node.js 20 or newer. If it is missing, the script prints one install command and stops. It does not install Node for you.

Stocks and indexes use `DATABASE_URL`. Mutual funds use `MF_DATABASE_URL`. The portfolio ledger never leaves the local SQLite file named by `PORTFOLIO_SQLITE_URL`.

## Create a Supabase database

1. Create a project at https://supabase.com/dashboard .
2. Open **Project Settings → Database**.
3. Under **Connection string**, choose the **URI** and **Session** mode (port **5432** on `*.pooler.supabase.com`).
4. Copy that URI into the setup prompt (or into `.env` as `DATABASE_URL`).
5. Create a second Supabase project for funds and paste its session pooler URI as `MF_DATABASE_URL`.

Do **not** use the direct host (`db.*.supabase.co`) or **Transaction** mode (port **6543**). Guided setup rejects those. If `sslmode` is missing, setup appends `sslmode=require` for Supabase URLs.

A non-Supabase Postgres URL is still accepted when `SELECT 1` succeeds (local or other hosted Postgres).

## Run it

From the repo root.

macOS and Linux:

```bash
./scripts/setup.sh
```

Windows, from Command Prompt or by double-clicking the file:

```bat
scripts\setup.bat
```

Both files only install `uv` (after you say yes) and Python 3.13, then run the same guide. Press Enter to accept a default shown in brackets.

If Node is missing or older than 20:

- Windows: `winget install OpenJS.NodeJS.LTS`
- macOS: `brew install node`
- Linux: install Node.js 20+ from https://nodejs.org/ (or use nvm / NodeSource). Do not rely on apt `nodejs` packages older than 20.

Install that, then run the setup script again.

## What each prompt does

1. **Postgres URL.** Required. The characters are hidden. The script prints Supabase session-pooler steps first. The URL must start with `postgres://` or `postgresql://`. Supabase direct and transaction-pooler URIs are rejected without connecting. The script runs `SELECT 1` before it writes `.env`. A bad URL is not saved, and the prompt is shown again. Connection failures print a short reason without echoing the URL.
2. **Local portfolio file.** Enter keeps `sqlite+aiosqlite:///./portfolio-service/portfolio.db`.
3. **Session secret.** Leave it blank and one is generated. It is written to `.env` and is not printed.
4. **Index seed.** Recommended. Loads about ten years of index history, which is what Home shows. It does not download the full history.
5. **Stock and fund names.** Off unless you say yes. A yes loads names only, up to a limit you choose (default 50). Prices and NAV are large and can be synced later.
6. **Stock OHLC (Yahoo).** Off unless you say yes. Syncs price history for active stock masters (`10y` default; you can choose `5y` / `max` and an optional limit).
7. **Stock fundamentals (Screener).** Off unless you say yes. Slow / rate-limited; default suggested limit is 10. Stored caps: 5 annual + 6 quarterly periods.
8. **Stock technicals + daily metrics.** Off unless you say yes. Needs OHLC first; default suggested limit is 10. Technicals persist latest trading day only; Yahoo metrics stay latest-only.
9. **Order-history workbook.** Optional. A blank line skips it. A path imports that workbook in append mode.
10. **Start now.** Recommended. Starts the API on http://127.0.0.1:8000/ui/ . The first visit should be **Create an account**. That account is empty until a workbook is imported.

On macOS and Linux the `.env` file is readable only by your user.

## Start it later

From the repo root, with `.env` already in place:

```bash
uv run uvicorn backend_api.app.main:app --host 127.0.0.1 --port 8000
```

Open http://127.0.0.1:8000/ui/ .

## Run setup again

Run the same script. It keeps the existing `.env` unless you say you want to reconfigure it. Stored passwords and the session secret are not printed. Schema updates, the local tables, and the UI build run again.

## Storage architecture

Wealth Orbit uses **separate databases on purpose**:

| Store | Env | Holds |
|-------|-----|--------|
| Supabase Postgres | `DATABASE_URL` | Stocks, indexes, stock `sync_jobs`; optional `public.portfolio_vault` ciphertext |
| Supabase Postgres | `MF_DATABASE_URL` | Mutual-fund `market_data` tables and fund `sync_jobs` |
| Local SQLite | `PORTFOLIO_SQLITE_URL` | Private portfolio ledger (users, holdings, transactions) until vault cutover |

### Multi-client vault (optional; Waves B+)

**PC / server connection to the stock project is the session pooler URL** — `DATABASE_URL` / `ALEMBIC_DATABASE_URL` in `.env` (port **5432** on `*.pooler.supabase.com`). Stock Alembic, stock/index sync, and PC vault read/write use that Postgres URL. Fund Alembic uses `ALEMBIC_MF_DATABASE_URL` / `MF_DATABASE_URL`. You do **not** need Email Auth.

After `alembic upgrade head` includes `018_portfolio_vault`, add vault env vars on the PC:

```bash
# Same session-pooler DATABASE_URL as market data (already required above).
PORTFOLIO_ENCRYPTION_SECRET=generate-a-long-random-string
VAULT_USER_ID=generate-or-pick-a-uuid   # same id pasted into Android setup
```

**Android** does **not** use the PC superuser URLs. Create a restricted stock role ([supabase/android_readonly_role.sql](../supabase/android_readonly_role.sql)) and a restricted fund role ([supabase/android_mf_readonly_role.sql](../supabase/android_mf_readonly_role.sql)), build **session pooler** URIs for those roles, and paste them into the Android **setup** screen with the encryption secret and `VAULT_USER_ID`.

Push local SQLite → encrypted vault (CLI):

```bash
uv run python portfolio-service/scripts/vault_migrate_push.py --dry-run
uv run python portfolio-service/scripts/vault_migrate_push.py
```

Or use **Vault** in the UI (`/ui/vault`) after sign-in: pull (type `PULL`), push, pull summary, PC-only reset. Push is refused when the remote vault is newer than the last PC pull or push.

Details: [design/2026-11-23-multi-client-e2e-portfolio-design.md](design/2026-11-23-multi-client-e2e-portfolio-design.md), [supabase/README.md](../supabase/README.md).

### GitHub Actions market refresh (optional)

Scheduled incremental updates for `market_data` indexes and seeded stock prices/metrics/technicals. The workflow passes `--skip-funds`, so CI does not refresh mutual-fund NAV. Workflow: [`.github/workflows/market-data-refresh.yml`](../.github/workflows/market-data-refresh.yml).

1. Run [supabase/gha_market_writer.sql](../supabase/gha_market_writer.sql) (set a strong password). Confirm that role **cannot** `SELECT` `public.portfolio_vault`.
2. Build a **Session** pooler URI for role `gha_market_writer`.
3. In the GitHub repo: **Settings → Secrets and variables → Actions** → create secret `MARKET_DATABASE_URL` with that URI.
4. Do **not** add `PORTFOLIO_ENCRYPTION_SECRET`, `VAULT_USER_ID`, or `SUPABASE_SERVICE_ROLE_KEY` to Actions secrets for this workflow.
5. Trigger **market-data-refresh** via **Actions → Run workflow**, or wait for the weekday schedule (`30 11 * * 1-5` UTC ≈ 17:00 IST).

### Mutual-fund NAV refresh (daily ~21:00 IST)

After fund masters and NAV history are seeded, incremental NAV updates run every day around 21:00 IST.

GitHub Actions workflow: [`.github/workflows/mf-data-refresh.yml`](../.github/workflows/mf-data-refresh.yml) (`30 15 * * *` UTC). Scheduled Actions jobs run from the default branch.

1. Run [supabase/gha_mf_writer.sql](../supabase/gha_mf_writer.sql) on the **MF** project (set a strong password).
2. Build a **Session** pooler URI for role `gha_mf_writer`.
3. Store that URI as GitHub Actions secret `MARKET_MF_DATABASE_URL`.
4. Do **not** put `MF_DATABASE_URL` superuser credentials, `PORTFOLIO_ENCRYPTION_SECRET`, or vault secrets in Actions.

Local daily cron (this machine, 21:00 IST):

```bash
0 21 * * * /absolute/path/to/scripts/refresh_mf_daily.sh
```

The wrapper writes `mf-refresh.log` in the repo root. Fund-only refresh needs `MF_DATABASE_URL` and does not need `DATABASE_URL`.

Local dry-run:

```bash
uv run python portfolio-service/scripts/ci/refresh_market_incremental.py --dry-run --skip-funds
uv run python portfolio-service/scripts/ci/refresh_market_incremental.py --dry-run --skip-stocks --skip-indexes
```

Optional repo Variables: `MARKET_REFRESH_STOCK_LIMIT`, `MARKET_REFRESH_FUND_LIMIT` (0 or unset = all seeded instruments).

**Persist (facts):** masters, OHLC / NAV / index history (default **10y**), fundamentals (5 annual + 6 quarterly periods), shareholding, latest Yahoo daily metrics, latest-day technical indicators, sync jobs.

**Derived snapshots:** technical indicators (SMA/EMA/RSI/MACD/BB/ATR) are computed from OHLC and stored for the **latest trading day only**. Screener `sma_200` is computed in SQL from prices.

**Do not put market history in SQLite.** Do not re-seed full technical history into Postgres. Bulk OHLC default is `10y`; use `max` only as an explicit opt-in for a few symbols.

When disk quota makes Supabase read-only, free space first, then reclaim:

```bash
uv run python portfolio-service/scripts/seed/trim_market_history.py --dry-run
uv run python portfolio-service/scripts/seed/trim_market_history.py --years 10
uv run alembic -c migrations/alembic.ini upgrade head
```

## India masters universe

Masters are identity rows (names/codes), not full market history.

| Domain | CSV under `data/seed/` | Size (approx) | Natural key |
|--------|------------------------|---------------|-------------|
| Stocks | `stocks.csv` equities | ~500 NSE names | `(exchange, trading_symbol)` |
| Stock sectors / industries | derived from `stocks.csv` | as listed in CSV | `(sector_name)`; `(sector_id, industry_name)` |
| Funds | `new_equity_only_updated.csv` | ~280 equity schemes | `scheme_code` |
| Fund AMCs / categories | derived from fund CSV | as listed in CSV | `(amc_name)`; category/subcategory pair |
| Indexes | `indices.csv` | ~12 | `index_code` |

Guided setup defaults stay small: recommended index history is about **10y** for Home; optional stock/fund seed is **names only** with a default limit of **50** (`--skip-prices` / `--skip-nav`). Full `max` OHLC/NAV/statements for every symbol is **not** part of install — use the [Bulk stock market data](#bulk-stock-market-data-after-masters-exist) CLIs below, or open a symbol and use **Update** sync buttons afterward.

Re-running masters seed upserts on those natural keys and must not create duplicate companies or schemes.

## Track beyond seed (India-first)

### How to add from the UI

1. **Stock:** open **Stocks** → click **Add stock** → enter an NSE symbol → choose history depth (`10 years` default / `5 years` / `Maximum available`) → Preview → **Add & sync history**.
2. **Fund:** open **Mutual funds** → **Add fund** → AMFI scheme code → depth → Preview → Add & sync.
3. **Index:** on **Home** → **Add index** → index code (+ Yahoo if not allowlisted) → depth → Add & sync.

Empty search that misses the catalog also offers **Add “CODE” as NSE symbol / scheme code?**  
After add, detail/Home **⋯ → Extend history** can pull `5y` / `10y` / `max` without inventing duplicate keys.

| Instrument | Identifier | Notes |
|------------|------------|-------|
| Stock | NSE `trading_symbol` | Runtime Yahoo ticker is `{symbol}.NS` |
| Mutual fund | AMFI `scheme_code` | Digits from MFAPI / mftool |
| Index | `index_code` + Yahoo `yf_symbol` | Allowlisted India codes can omit Yahoo; others require an explicit India Yahoo symbol |

Non-goals: US tickers, bulk exchange import, watchlists. Seed CLI remains the bulk path; the UI is single-instrument add. Re-adding an already-tracked code is idempotent (`status: existing`). Rebuild/serve `frontend-react` from this branch so the labeled **Add stock** / **Add fund** buttons are visible.

```bash
# Optional API (same behavior as the Add dialog; default history_period=10y)
curl -X POST "$API/market-data/instruments/stocks?enqueue_history=true&history_period=10y" \
  -H 'Content-Type: application/json' \
  -d '{"trading_symbol":"RELIANCE"}'
```

## Seed flags

Reference CSVs live under `data/seed/`. With `DATABASE_URL` and `MF_DATABASE_URL` set:

```bash
# Indexes: masters + ~10y history for Home
uv run python portfolio-service/scripts/seed/run_seed_indexes.py --data-dir data/seed --index-period 10y

# Masters only (no OHLC / NAV) — matches guided setup
uv run python portfolio-service/scripts/seed/run_seed_stocks.py --data-dir data/seed --skip-prices --limit 50
uv run python portfolio-service/scripts/seed/run_seed_funds.py --data-dir data/seed --skip-nav --limit 50

# Optional capped masters + matching history/fundamentals/technicals (same CSV-order universe)
uv run python portfolio-service/scripts/seed/run_seed_stocks.py --data-dir data/seed --limit 20
uv run python portfolio-service/scripts/seed/run_seed_stocks.py --with-fundamentals --limit 5
uv run python portfolio-service/scripts/seed/run_seed_stocks.py --with-technicals --limit 10
uv run python portfolio-service/scripts/seed/run_seed_funds.py --data-dir data/seed --limit 10

# Orchestrator: prefer skips/limits — history defaults to 10y (prices, indexes, NAV retention)
uv run python portfolio-service/scripts/seed/run_all_seeds.py --data-dir data/seed --skip-prices --skip-nav --limit 50
uv run python portfolio-service/scripts/seed/run_all_seeds.py --only stocks --limit 20
```

Useful flags: `--dry-run`, `--limit N` (caps masters **and** the matching history/NAV/fundamentals/metrics universe on `run_seed_*` and `run_all_seeds`), `--price-period 10y`, `--index-period 10y`, `--nav-period 10y`, `--skip-masters`, `--skip-prices`, `--skip-nav`. For stocks, `--with-fundamentals` and `--with-technicals` are off unless you pass them. Seeders **prune rows older than the chosen period** after upsert (default 10y). Pass `--period max` / `--index-period max` / `--nav-period max` only as an explicit opt-in.

```bash
uv run python portfolio-service/scripts/load_reference_data.py --data-dir data/seed
```

## Bulk stock market data (after masters exist)

These read `market_data.stock_reference` where `is_active` (same universe as the seeders). Guided setup stays small on purpose — run these after install when you want a full research catalog.

### 1. OHLC prices (Yahoo)

```bash
# all active symbols, 10y history
uv run python portfolio-service/scripts/sync_yfinance.py --period 10y
# or longer
uv run python portfolio-service/scripts/sync_yfinance.py --period max
# optional: --limit N, --dry-run
```

Same path as `seed_stock_prices` / `run_seed_stocks.py` (without `--skip-prices`).

### 2. Fundamentals + shareholding (Screener)

Slow / rate-limited — default ~3s delay between symbols.

```bash
uv run python portfolio-service/scripts/seed/run_seed_stocks.py \
  --skip-masters --skip-prices --with-fundamentals
# or directly:
uv run python portfolio-service/scripts/seed/seed_fundamentals.py
# start small first
uv run python portfolio-service/scripts/seed/seed_fundamentals.py --limit 10 --delay 0.5
```

### 3. Latest-day technicals + daily metrics (Yahoo)

Requires OHLC already loaded. Persists **latest trading day** technical indicators and **latest** Yahoo ratios only (no historical technical series).

```bash
uv run python portfolio-service/scripts/seed/run_seed_stocks.py \
  --skip-masters --skip-prices --with-technicals
# or directly:
uv run python portfolio-service/scripts/seed/seed_stock_technicals.py
uv run python portfolio-service/scripts/seed/seed_stock_technicals.py --limit 10 --delay 0.5
```

If inserts fail with `read-only transaction`, the Supabase project is over disk quota or paused. Fix that in the dashboard (or run `trim_market_history.py` once writable), then re-run. The seeder **stops immediately** on persistent read-only instead of retrying every symbol.

`seed_stock_technicals.py` can skip symbols that already have daily metrics when running metrics-only (`--skip-technicals`).

## Import a workbook later

```bash
uv run python portfolio-service/scripts/import_transactions.py /path/to/Mutual_Funds_Order_History.xlsx --mode append
```

`--mode append` skips source rows that were already imported. `--mode update` rebuilds that file's transactions and holdings when the same export has corrections. A redemption for units bought before the report window is stored as an opening balance so the holding does not go negative.

The importer classifies short-term, ultra-short-term, liquid, money-market, corporate-bond, and gilt funds as debt. Other imported mutual funds are classified as equity. Those labels can be corrected later.

## Add a stock screen plugin

Stock screens are Python files under `screens/stock/`. Built-ins live in `screens/stock/built_in/`. Operator screens go in `screens/stock/user/`.

1. Copy a sample from `screens/stock/built_in/` into `screens/stock/user/`.
2. Keep `SCREEN_ID`, `SCREEN_META`, and `screen(stocks, params)` — see `screens/README.md`.
3. Open **Stocks → Screener → Refresh screens** (or `POST /api/v1/market-data/stocks/screens/refresh`).
4. Run the screen. Results use stored metrics only (no live scrape).

Invalid files are rejected with clear errors and stay out of the runnable list. Disable without deleting by adding the id to `disabled_ids` in `screens/registry.yaml`.

## Forgotten password

There is no password-reset email. The account lives in the local SQLite file. Clear `password_hash` for that user:

```bash
sqlite3 portfolio-service/portfolio.db "UPDATE users SET password_hash = NULL WHERE full_name = 'Your Name';"
```

Sign-up refuses a name that is already stored. Use another name, or remove that user from the file before creating the account again.

## Glossary chat (release 1.11)

The **Glossary** page (`/ui/glossary`) is a full-height, multi-session educational chat. Facts come from [docs/varsity_docs/glossary_seed.json](varsity_docs/glossary_seed.json) and, when ingested, a local Varsity corpus — not live prices, portfolio data, or redistributed PDF text.

- **Scope:** definitions and citations; buy/sell/switch advice and Varsity dump/redistribute requests are refused.
- **UI:** ChatGPT-style workspace — session sidebar (New chat / switch / delete), scrollable thread, docked composer. Sessions persist in the browser (`localStorage`); they are not stored on the server.
- **Varsity PDFs** under `docs/varsity_docs/` are local offline copies (gitignored). Extracted markdown + RAG index (`extracted/`, `.rag_index/`) are also gitignored — Varsity © Zerodha; do not redistribute.
- **Modes** (multi-turn `POST /glossary/agent/chat`):
  1. `multi_agent` — LangGraph Router→Retriever→Answerer→Critic when a local RAG index exists **and** an LLM provider key is set.
  2. `agent` — Groq/OpenAI seed tool-calling agent when the index is missing but a provider key is set.
  3. `fallback` — deterministic seed matcher when no LLM key is available (or on agent errors).
- The single-turn `POST /glossary/chat` endpoint always uses the seed matcher.

### Local corpus ingest (POC)

After placing Varsity PDFs under `docs/varsity_docs/` (see `chapter_index.json` `pdf_local` names):

```bash
uv run python portfolio-service/scripts/glossary/ingest_varsity_corpus.py
```

Rebuild when PDFs change. Answers show a **Sources** accordion (module/chapter/URL/excerpt) when citations are present.

### Model switching

Chat models are selected via env (no code edits). See [.env.example](../.env.example):

| Variable | Purpose |
|----------|---------|
| `GLOSSARY_LLM_PROVIDER` | `groq` (default) \| `openai` \| `openai_compatible` |
| `GLOSSARY_LLM_MODEL` | Provider model id (default `openai/gpt-oss-120b` on Groq) |
| `GLOSSARY_LLM_BASE_URL` | Required for `openai_compatible` gateways |
| `GROQ_API_KEY` | When provider=`groq` |
| `OPENAI_API_KEY` | When provider=`openai` or `openai_compatible` |

Examples:

```bash
# Groq (default)
GLOSSARY_LLM_PROVIDER=groq
GLOSSARY_LLM_MODEL=openai/gpt-oss-120b
GROQ_API_KEY=...

# OpenAI
GLOSSARY_LLM_PROVIDER=openai
GLOSSARY_LLM_MODEL=gpt-4o-mini
OPENAI_API_KEY=...

# Compatible endpoint (Together / Fireworks / local vLLM)
GLOSSARY_LLM_PROVIDER=openai_compatible
GLOSSARY_LLM_BASE_URL=https://api.together.xyz/v1
GLOSSARY_LLM_MODEL=...
OPENAI_API_KEY=...
```

- **Public endpoints** (no session):
  - `POST /api/v1/glossary/chat` — one message: `{"message": "What is IPO?"}` → `kind`, `definition`, `sources`.
  - `POST /api/v1/glossary/agent/chat` — multi-turn: `{"messages": [{"role":"user","content":"What is NAV?"}]}` → `assistant_message`, `mode`, optional `citations` / `agent_trace`.
  - `GET /api/v1/glossary/terms` — browse curated terms.

With the API running on port 8000:

```bash
curl -s -X POST http://127.0.0.1:8000/api/v1/glossary/chat \
  -H 'Content-Type: application/json' \
  -d '{"message":"What is IPO?"}'
```

Release exit checks:

```bash
uv run pytest tests/test_glossary_*.py -q
```

## Contributors

| Topic | Doc |
|-------|-----|
| Repo layout & dual DB | [README.md](README.md), [data/overview.md](data/overview.md) |
| API surface | [api/overview.md](api/overview.md) |
| Engineering terms | [glossary-engineering.md](glossary-engineering.md) |
| Local release outlines (gitignored) | `docs/releases/` on your machine |
| Optional Home USD/INR | Set `EXCHANGE_RATE_API_KEY` in `.env` ([ExchangeRate-API](https://www.exchangerate-api.com/)) — never commit the key |

Tests: `uv run pytest` from repo root; React unit tests: `cd frontend-react && npm test`.
