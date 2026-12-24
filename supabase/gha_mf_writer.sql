-- Template: GitHub Actions mutual-fund writer role (session pooler).
-- Run as a privileged user on the MF project, then store a Session pooler URI
-- for this role as GitHub Actions secret MARKET_MF_DATABASE_URL.
--
-- This role writes market_data on the fund project only. It has no vault grants.
-- Adjust password before running.

DO $$
BEGIN
  IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'gha_mf_writer') THEN
    CREATE ROLE gha_mf_writer LOGIN PASSWORD 'replace-with-strong-password';
  END IF;
END $$;

GRANT USAGE ON SCHEMA market_data TO gha_mf_writer;
GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA market_data TO gha_mf_writer;
GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA market_data TO gha_mf_writer;

ALTER DEFAULT PRIVILEGES IN SCHEMA market_data
  GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO gha_mf_writer;
ALTER DEFAULT PRIVILEGES IN SCHEMA market_data
  GRANT USAGE, SELECT ON SEQUENCES TO gha_mf_writer;

REVOKE CREATE ON SCHEMA public FROM gha_mf_writer;

-- Then in Supabase: Session pooler URI with user gha_mf_writer →
-- GitHub repo Settings → Secrets → MARKET_MF_DATABASE_URL
