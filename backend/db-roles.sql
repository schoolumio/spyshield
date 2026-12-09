-- Least-privilege database access (run once per environment as a superuser; passwords come from the secret manager).
-- The API connects as spyshield_app and cannot alter schema. Migrations run as spyshield_migrator.
CREATE ROLE spyshield_migrator LOGIN PASSWORD :'migrator_password';
CREATE ROLE spyshield_app LOGIN PASSWORD :'app_password';
GRANT CONNECT ON DATABASE spyshield TO spyshield_migrator, spyshield_app;
GRANT USAGE, CREATE ON SCHEMA public TO spyshield_migrator;
GRANT USAGE ON SCHEMA public TO spyshield_app;
ALTER DEFAULT PRIVILEGES FOR ROLE spyshield_migrator IN SCHEMA public GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO spyshield_app;
ALTER DEFAULT PRIVILEGES FOR ROLE spyshield_migrator IN SCHEMA public GRANT USAGE, SELECT ON SEQUENCES TO spyshield_app;
-- Audit log is append-only for the application role:
--   (after first migration) REVOKE UPDATE, DELETE ON audit_log FROM spyshield_app;  -- then grant UPDATE(user_id, meta) only if account deletion anonymisation must run as the app role.
REVOKE ALL ON DATABASE spyshield FROM PUBLIC;
