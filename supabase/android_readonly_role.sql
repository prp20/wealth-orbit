-- Template: restricted role for Android app (session pooler).
-- Run as a privileged Supabase/Postgres user, then create a pooler URI for this role
-- and paste that URI into Android setup — NOT the postgres superuser URL.
--
-- Adjust password before running.

DO $$
BEGIN
  IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'wealth_orbit_android') THEN
    CREATE ROLE wealth_orbit_android LOGIN PASSWORD 'replace-with-strong-password';
  END IF;
  IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'wealth_orbit_android_agent') THEN
    CREATE ROLE wealth_orbit_android_agent NOLOGIN;
  END IF;
END $$;

GRANT USAGE ON SCHEMA market_data TO wealth_orbit_android;
GRANT SELECT ON ALL TABLES IN SCHEMA market_data TO wealth_orbit_android;
ALTER DEFAULT PRIVILEGES IN SCHEMA market_data
  GRANT SELECT ON TABLES TO wealth_orbit_android;

GRANT USAGE ON SCHEMA market_data TO wealth_orbit_android_agent;
GRANT SELECT ON ALL TABLES IN SCHEMA market_data TO wealth_orbit_android_agent;
ALTER DEFAULT PRIVILEGES IN SCHEMA market_data
  GRANT SELECT ON TABLES TO wealth_orbit_android_agent;
GRANT wealth_orbit_android_agent TO wealth_orbit_android;

-- Explicitly no market writes
REVOKE INSERT, UPDATE, DELETE, TRUNCATE ON ALL TABLES IN SCHEMA market_data FROM wealth_orbit_android;
REVOKE INSERT, UPDATE, DELETE, TRUNCATE ON ALL TABLES IN SCHEMA market_data FROM wealth_orbit_android_agent;
REVOKE ALL ON TABLE public.portfolio_vault FROM wealth_orbit_android_agent;

GRANT USAGE ON SCHEMA public TO wealth_orbit_android;
GRANT SELECT ON TABLE public.portfolio_vault TO wealth_orbit_android;
GRANT INSERT, UPDATE ON TABLE public.portfolio_vault TO wealth_orbit_android;
-- Still no DELETE / reset.

ALTER TABLE public.portfolio_vault ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS portfolio_vault_android_select ON public.portfolio_vault;
CREATE POLICY portfolio_vault_android_select ON public.portfolio_vault
  FOR SELECT TO wealth_orbit_android
  USING (user_id::text = current_setting('app.vault_user_id', true));

DROP POLICY IF EXISTS portfolio_vault_android_insert ON public.portfolio_vault;
CREATE POLICY portfolio_vault_android_insert ON public.portfolio_vault
  FOR INSERT TO wealth_orbit_android
  WITH CHECK (user_id::text = current_setting('app.vault_user_id', true));

DROP POLICY IF EXISTS portfolio_vault_android_update ON public.portfolio_vault;
CREATE POLICY portfolio_vault_android_update ON public.portfolio_vault
  FOR UPDATE TO wealth_orbit_android
  USING (user_id::text = current_setting('app.vault_user_id', true))
  WITH CHECK (user_id::text = current_setting('app.vault_user_id', true));

-- Then in Supabase dashboard / connection strings, build a Session pooler URI
-- using user wealth_orbit_android and paste into Android setup.
-- Learn/agent queries SET ROLE wealth_orbit_android_agent so they cannot read or write vault rows.
