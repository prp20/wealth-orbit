-- Template: restricted role for Android mutual-fund reads (session pooler).
-- Run as a privileged user on the MF project, then create a pooler URI for this role
-- and paste that URI into Android setup as mf_pooler_url — NOT the MF_DATABASE_URL superuser URL.
--
-- Adjust password before running. This role has no vault grants.

DO $$
BEGIN
  IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'wealth_orbit_android_mf') THEN
    CREATE ROLE wealth_orbit_android_mf LOGIN PASSWORD 'replace-with-strong-password';
  END IF;
END $$;

GRANT USAGE ON SCHEMA market_data TO wealth_orbit_android_mf;
GRANT SELECT ON ALL TABLES IN SCHEMA market_data TO wealth_orbit_android_mf;
ALTER DEFAULT PRIVILEGES IN SCHEMA market_data
  GRANT SELECT ON TABLES TO wealth_orbit_android_mf;

-- Explicitly no market writes
REVOKE INSERT, UPDATE, DELETE, TRUNCATE ON ALL TABLES IN SCHEMA market_data FROM wealth_orbit_android_mf;

-- Then in Supabase dashboard / connection strings, build a Session pooler URI
-- using user wealth_orbit_android_mf and paste into Android setup.
