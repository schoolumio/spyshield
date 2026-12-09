-- SpyShield schema v1. Contains NO call content, audio, contacts, messages or installed-app inventories.
CREATE EXTENSION IF NOT EXISTS pgcrypto;
CREATE EXTENSION IF NOT EXISTS citext;

CREATE TABLE users (
  id            uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  email         citext NOT NULL UNIQUE,
  password_hash text   NOT NULL,
  created_at    timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE refresh_tokens (
  id          uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id     uuid NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  family_id   uuid NOT NULL,
  token_hash  text NOT NULL UNIQUE,            -- sha256 of the opaque token; the token itself is never stored
  expires_at  timestamptz NOT NULL,
  revoked_at  timestamptz,
  created_at  timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX refresh_tokens_user_idx ON refresh_tokens(user_id);
CREATE INDEX refresh_tokens_family_idx ON refresh_tokens(family_id);

CREATE TABLE devices (
  id          uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id     uuid NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  platform    text NOT NULL CHECK (platform IN ('android','ios')),
  push_token  text NOT NULL,
  app_version text NOT NULL,
  updated_at  timestamptz NOT NULL DEFAULT now(),
  UNIQUE (user_id, push_token)
);

CREATE TABLE consents (
  user_id    uuid PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
  analytics  boolean NOT NULL DEFAULT false,
  sync       boolean NOT NULL DEFAULT false,
  assistant  boolean NOT NULL DEFAULT false,
  updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE consent_log (
  id         bigserial PRIMARY KEY,
  user_id    uuid NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  purpose    text NOT NULL CHECK (purpose IN ('analytics','sync','assistant')),
  granted    boolean NOT NULL,
  at         timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE entitlements (
  user_id    uuid PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
  premium    boolean NOT NULL DEFAULT false,
  source     text,
  product_id text,
  expires_at timestamptz,
  updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE purchases (
  id          uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id     uuid NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  platform    text NOT NULL CHECK (platform IN ('google','apple')),
  product_id  text NOT NULL,
  token_hash  text NOT NULL UNIQUE,            -- purchase tokens are hashed; they are bearer secrets
  state       text NOT NULL,
  expires_at  timestamptz,
  verified_at timestamptz NOT NULL DEFAULT now()
);

-- Optional multi-device sync (Premium + consent). Summary metadata only.
CREATE TABLE synced_incidents (
  user_id        uuid NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  id             text NOT NULL,
  ts             bigint NOT NULL,
  classification text NOT NULL CHECK (classification IN ('CONFIRMED','SUSPICIOUS','UNKNOWN','CLEAR')),
  phase          text NOT NULL CHECK (phase IN ('RAISED','RESOLVED')),
  source         text NOT NULL,
  indicators     text[] NOT NULL DEFAULT '{}',
  PRIMARY KEY (user_id, id)
);
CREATE INDEX synced_incidents_ts_idx ON synced_incidents(user_id, ts);

-- Audit trail. user_id is nullable and NOT a foreign key so records survive account deletion
-- in anonymised form; ip is stored only as a keyed hash.
CREATE TABLE audit_log (
  id       bigserial PRIMARY KEY,
  at       timestamptz NOT NULL DEFAULT now(),
  user_id  uuid,
  action   text NOT NULL,
  ip_hash  text,
  meta     jsonb NOT NULL DEFAULT '{}'
);
CREATE INDEX audit_log_user_idx ON audit_log(user_id, at);
