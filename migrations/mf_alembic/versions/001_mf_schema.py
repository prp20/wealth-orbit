"""Create mutual-fund market_data tables on the MF project.

benchmark_index_id is a UUID with no foreign key to index_reference.
Index names and history live on DATABASE_URL and are resolved in application code.
"""
from alembic import op

revision = "001_mf_schema"
down_revision = None
branch_labels = None
depends_on = None


def upgrade():
    if op.get_bind().dialect.name != "postgresql":
        return
    op.execute("CREATE SCHEMA IF NOT EXISTS market_data")
    op.execute(
        """CREATE TABLE IF NOT EXISTS market_data.data_sources (
      source_id uuid PRIMARY KEY,
      source_name varchar(150) NOT NULL UNIQUE,
      status varchar(20) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'INACTIVE')),
      created_at timestamptz NOT NULL DEFAULT now(),
      updated_at timestamptz NOT NULL DEFAULT now())"""
    )
    op.execute(
        """CREATE TABLE IF NOT EXISTS market_data.amc_reference (
      amc_id uuid PRIMARY KEY,
      amc_name varchar(200) NOT NULL UNIQUE,
      amc_code varchar(50) UNIQUE,
      is_active boolean NOT NULL DEFAULT true,
      created_at timestamptz NOT NULL DEFAULT now(),
      updated_at timestamptz NOT NULL DEFAULT now())"""
    )
    op.execute(
        """CREATE TABLE IF NOT EXISTS market_data.mutual_fund_categories (
      category_id uuid PRIMARY KEY,
      category_name varchar(100) NOT NULL UNIQUE,
      created_at timestamptz NOT NULL DEFAULT now(),
      updated_at timestamptz NOT NULL DEFAULT now())"""
    )
    op.execute(
        """CREATE TABLE IF NOT EXISTS market_data.mutual_fund_subcategories (
      subcategory_id uuid PRIMARY KEY,
      category_id uuid NOT NULL REFERENCES market_data.mutual_fund_categories(category_id),
      subcategory_name varchar(150) NOT NULL,
      created_at timestamptz NOT NULL DEFAULT now(),
      updated_at timestamptz NOT NULL DEFAULT now(),
      CONSTRAINT uq_subcategory_name UNIQUE (category_id, subcategory_name))"""
    )
    op.execute(
        """CREATE TABLE IF NOT EXISTS market_data.mutual_fund_reference (
      scheme_id uuid PRIMARY KEY,
      scheme_code varchar(50) UNIQUE,
      scheme_name varchar(250) NOT NULL,
      amc_id uuid NOT NULL REFERENCES market_data.amc_reference(amc_id),
      subcategory_id uuid NOT NULL REFERENCES market_data.mutual_fund_subcategories(subcategory_id),
      benchmark_index_id uuid,
      plan_type varchar(20) NOT NULL CHECK (plan_type IN ('DIRECT', 'REGULAR')),
      option_type varchar(30) NOT NULL CHECK (option_type IN ('GROWTH', 'IDCW')),
      is_active boolean NOT NULL DEFAULT true,
      created_at timestamptz NOT NULL DEFAULT now(),
      updated_at timestamptz NOT NULL DEFAULT now())"""
    )
    op.execute("CREATE INDEX IF NOT EXISTS idx_scheme_amc ON market_data.mutual_fund_reference(amc_id)")
    op.execute("CREATE INDEX IF NOT EXISTS idx_scheme_benchmark ON market_data.mutual_fund_reference(benchmark_index_id)")
    op.execute("CREATE INDEX IF NOT EXISTS idx_scheme_subcategory ON market_data.mutual_fund_reference(subcategory_id)")
    op.execute(
        """CREATE TABLE IF NOT EXISTS market_data.mutual_fund_nav_history (
      scheme_id uuid NOT NULL REFERENCES market_data.mutual_fund_reference(scheme_id),
      nav_date date NOT NULL,
      nav numeric(20,6) NOT NULL CHECK (nav > 0),
      source_id uuid NOT NULL REFERENCES market_data.data_sources(source_id),
      created_at timestamptz NOT NULL DEFAULT now(),
      updated_at timestamptz NOT NULL DEFAULT now(),
      PRIMARY KEY (scheme_id, nav_date))"""
    )
    op.execute(
        """CREATE TABLE IF NOT EXISTS market_data.data_source_priorities (
      source_id uuid NOT NULL REFERENCES market_data.data_sources(source_id),
      asset_type varchar(20) NOT NULL CHECK (asset_type IN ('MUTUAL_FUND')),
      priority integer NOT NULL CHECK (priority > 0),
      is_enabled boolean NOT NULL DEFAULT true,
      created_at timestamptz NOT NULL DEFAULT now(),
      updated_at timestamptz NOT NULL DEFAULT now(),
      PRIMARY KEY (source_id, asset_type),
      UNIQUE (asset_type, priority))"""
    )
    op.execute(
        """CREATE TABLE IF NOT EXISTS market_data.ingestion_runs (
      run_id uuid PRIMARY KEY,
      source_id uuid NOT NULL REFERENCES market_data.data_sources(source_id),
      asset_type varchar(20) NOT NULL CHECK (asset_type IN ('MUTUAL_FUND')),
      started_at timestamptz NOT NULL DEFAULT now(),
      completed_at timestamptz,
      status varchar(30) NOT NULL DEFAULT 'RUNNING'
        CHECK (status IN ('RUNNING', 'SUCCESS', 'PARTIAL_SUCCESS', 'FAILED')),
      records_inserted integer NOT NULL DEFAULT 0,
      records_updated integer NOT NULL DEFAULT 0,
      records_failed integer NOT NULL DEFAULT 0,
      created_at timestamptz NOT NULL DEFAULT now(),
      CHECK (records_inserted >= 0 AND records_updated >= 0 AND records_failed >= 0))"""
    )
    op.execute(
        """CREATE TABLE IF NOT EXISTS market_data.ingestion_errors (
      error_id uuid PRIMARY KEY,
      run_id uuid NOT NULL REFERENCES market_data.ingestion_runs(run_id),
      asset_type varchar(20) NOT NULL CHECK (asset_type IN ('MUTUAL_FUND')),
      scheme_id uuid NOT NULL REFERENCES market_data.mutual_fund_reference(scheme_id),
      observation_date date NOT NULL,
      error_message text,
      retry_count integer NOT NULL DEFAULT 0 CHECK (retry_count >= 0),
      next_retry_at timestamptz,
      status varchar(30) NOT NULL DEFAULT 'PENDING'
        CHECK (status IN ('PENDING', 'RETRYING', 'RESOLVED', 'PERMANENT_FAILURE')),
      created_at timestamptz NOT NULL DEFAULT now(),
      updated_at timestamptz NOT NULL DEFAULT now())"""
    )
    op.execute(
        """CREATE TABLE IF NOT EXISTS market_data.sync_jobs (
      job_id uuid PRIMARY KEY DEFAULT gen_random_uuid(), entity_type varchar(20) NOT NULL,
      entity_key varchar(255) NOT NULL, sync_type varchar(40) NOT NULL, force_sync boolean NOT NULL DEFAULT false,
      status varchar(20) NOT NULL DEFAULT 'QUEUED', progress_percent numeric(5,2) NOT NULL DEFAULT 0,
      records_total integer, records_processed integer NOT NULL DEFAULT 0, current_item varchar(255),
      queued_at timestamptz NOT NULL DEFAULT now(), started_at timestamptz, completed_at timestamptz,
      last_error text, result jsonb, created_at timestamptz NOT NULL DEFAULT now(), updated_at timestamptz NOT NULL DEFAULT now(),
      CHECK(entity_type IN ('MUTUAL_FUND')), CHECK(status IN ('QUEUED','RUNNING','SUCCEEDED','FAILED','CANCELLED')),
      CHECK(progress_percent BETWEEN 0 AND 100))"""
    )
    op.execute("CREATE INDEX IF NOT EXISTS ix_sync_jobs_queue ON market_data.sync_jobs(status, queued_at)")
    op.execute(
        """CREATE UNIQUE INDEX IF NOT EXISTS uq_sync_jobs_active
        ON market_data.sync_jobs(entity_type, entity_key, sync_type)
        WHERE status IN ('QUEUED','RUNNING')"""
    )
    op.execute(
        """CREATE TABLE IF NOT EXISTS market_data.mutual_fund_metric_snapshots (
      metric_snapshot_id uuid PRIMARY KEY DEFAULT gen_random_uuid(), scheme_id uuid NOT NULL REFERENCES market_data.mutual_fund_reference(scheme_id),
      as_of_date date NOT NULL, metric_period varchar(10) NOT NULL,
      current_nav numeric(24,8), trailing_return numeric(18,10), cagr numeric(18,10),
      rolling_latest numeric(18,10), rolling_min numeric(18,10), rolling_max numeric(18,10), rolling_median numeric(18,10),
      standard_deviation numeric(18,10), sharpe numeric(18,10), sortino numeric(18,10), maximum_drawdown numeric(18,10),
      alpha numeric(18,10), beta numeric(18,10), tracking_error numeric(18,10), information_ratio numeric(18,10),
      benchmark_index_id uuid, benchmark_as_of_date date,
      observations integer NOT NULL DEFAULT 0, aligned_observations integer NOT NULL DEFAULT 0,
      risk_free_rate numeric(18,10), annualization_factor integer NOT NULL DEFAULT 252,
      available boolean NOT NULL DEFAULT true, reason text, calculation_version varchar(30) NOT NULL DEFAULT 'v1',
      created_at timestamptz NOT NULL DEFAULT now(), updated_at timestamptz NOT NULL DEFAULT now(),
      UNIQUE(scheme_id, as_of_date, metric_period, calculation_version))"""
    )
    op.execute(
        """CREATE TABLE IF NOT EXISTS market_data.mutual_fund_enrichment (
      enrichment_id uuid PRIMARY KEY DEFAULT gen_random_uuid(), scheme_id uuid NOT NULL REFERENCES market_data.mutual_fund_reference(scheme_id),
      as_of_date date NOT NULL, aum numeric(30,8), expense_ratio numeric(18,10), exit_load text,
      yield_to_maturity numeric(18,10), yield_to_maturity_unit varchar(20), fund_manager text, rating text,
      fund_house text, scheme_type text, scheme_category text, scheme_start_date date,
      source_id uuid REFERENCES market_data.data_sources(source_id), provider_status varchar(20) NOT NULL DEFAULT 'AVAILABLE',
      raw_payload_hash varchar(64), warnings jsonb NOT NULL DEFAULT '[]'::jsonb,
      created_at timestamptz NOT NULL DEFAULT now(), updated_at timestamptz NOT NULL DEFAULT now(),
      UNIQUE(scheme_id, as_of_date, source_id))"""
    )
    op.execute("CREATE INDEX IF NOT EXISTS ix_mf_metrics_lookup ON market_data.mutual_fund_metric_snapshots(scheme_id, as_of_date DESC)")
    op.execute("CREATE INDEX IF NOT EXISTS ix_mf_metrics_benchmark ON market_data.mutual_fund_metric_snapshots(benchmark_index_id)")
    op.execute("CREATE INDEX IF NOT EXISTS ix_mf_enrichment_lookup ON market_data.mutual_fund_enrichment(scheme_id, as_of_date DESC)")
    op.execute(
        """CREATE TABLE IF NOT EXISTS market_data.mutual_fund_portfolio_disclosures (
      disclosure_id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
      scheme_id uuid NOT NULL REFERENCES market_data.mutual_fund_reference(scheme_id),
      as_of_date date NOT NULL,
      source_name varchar(80) NOT NULL DEFAULT 'seed',
      source_id uuid REFERENCES market_data.data_sources(source_id),
      equity_pct numeric(18,10),
      debt_pct numeric(18,10),
      cash_pct numeric(18,10),
      other_pct numeric(18,10),
      raw_payload_hash varchar(64),
      warnings jsonb NOT NULL DEFAULT '[]'::jsonb,
      created_at timestamptz NOT NULL DEFAULT now(),
      updated_at timestamptz NOT NULL DEFAULT now(),
      UNIQUE(scheme_id, as_of_date, source_name))"""
    )
    op.execute(
        """CREATE TABLE IF NOT EXISTS market_data.mutual_fund_portfolio_holdings (
      holding_id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
      disclosure_id uuid NOT NULL REFERENCES market_data.mutual_fund_portfolio_disclosures(disclosure_id) ON DELETE CASCADE,
      security_name text NOT NULL,
      isin varchar(20),
      sector text,
      market_cap_bucket varchar(20),
      instrument_type varchar(30) NOT NULL DEFAULT 'EQUITY',
      weight_pct numeric(18,10) NOT NULL,
      created_at timestamptz NOT NULL DEFAULT now(),
      updated_at timestamptz NOT NULL DEFAULT now())"""
    )
    op.execute(
        """CREATE INDEX IF NOT EXISTS ix_mf_holdings_disclosure
           ON market_data.mutual_fund_portfolio_holdings(disclosure_id)"""
    )
    op.execute(
        """CREATE INDEX IF NOT EXISTS ix_mf_holdings_isin
           ON market_data.mutual_fund_portfolio_holdings(isin)"""
    )
    op.execute(
        """CREATE TABLE IF NOT EXISTS market_data.mutual_fund_manager_assignments (
      assignment_id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
      scheme_id uuid NOT NULL REFERENCES market_data.mutual_fund_reference(scheme_id),
      manager_name text NOT NULL,
      start_date date NOT NULL,
      end_date date,
      is_current boolean NOT NULL DEFAULT true,
      source_name varchar(80) NOT NULL DEFAULT 'enrichment',
      created_at timestamptz NOT NULL DEFAULT now(),
      updated_at timestamptz NOT NULL DEFAULT now(),
      UNIQUE(scheme_id, manager_name, start_date))"""
    )
    op.execute(
        """CREATE INDEX IF NOT EXISTS ix_mf_manager_scheme
           ON market_data.mutual_fund_manager_assignments(scheme_id, is_current DESC, start_date DESC)"""
    )


def downgrade():
    return
