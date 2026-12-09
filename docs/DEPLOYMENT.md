# Deployment Guide

## Environments
`dev` (local, docker compose) → `staging` → `prod`. Android flavors `dev|staging|prod` set `BACKEND_URL`, `ENVIRONMENT`, TLS pins, product IDs.

## Backend
1. Provision PostgreSQL 16 (TLS on), Redis 7, secret manager.
2. Create roles with `backend/db-roles.sql` (migrator vs. app; app cannot change schema).
3. Secrets (never in git): `DATABASE_URL`, `JWT_SECRET` (≥32 random bytes), `AUDIT_HMAC_KEY`, `REDIS_URL`, `METRICS_TOKEN`, optional `GOOGLE_PLAY_SERVICE_ACCOUNT_JSON`, `APPLE_BUNDLE_ID`/`APPLE_ROOT_CA_PEM`, `FCM_PROJECT_ID` (+ service account), `APNS_TEAM_ID/KEY_ID/PRIVATE_KEY/TOPIC`, `ANTHROPIC_API_KEY`/`ASSISTANT_MODEL`. See `backend/.env.example`.
4. CI builds image `ghcr.io/<org>/spyshield-backend:<sha>`. Run migration job (`deploy/k8s/backend.yaml`) **before** rolling the Deployment; migrations are forward-only and idempotent per-version.
5. Terminate TLS at the ingress, set `TRUST_PROXY=true`; expose only `/api/*`. Keep `/metrics` internal (token-protected).
6. Probes: `/healthz` (liveness), `/readyz` (DB). Alerts on 5xx rate, auth failures, refresh-reuse events, p95 latency.
7. Backups: daily PITR; test restore quarterly. Rotation: JWT secret by dual-key rollout: move the old value to `JWT_SECRET_PREVIOUS`, set the new `JWT_SECRET`, deploy, and remove the previous one after `ACCESS_TOKEN_TTL_SECONDS` (default 15 min). Refresh tokens are opaque and unaffected.

## Android
* Create Play app, enable Play App Signing; upload key kept offline; CI release job reads `ANDROID_UPLOAD_KEYSTORE_B64` etc. from the protected `production` environment.
* Create subscription products in Play Console; the IDs are the `PREMIUM_PRODUCT_IDS` buildConfigField in `android/app/build.gradle.kts` (defaults `spyshield_premium_monthly,spyshield_premium_yearly`; edit to match Play). Prices are never set in code.
* Set TLS pins (`TLS_PINS` var): include current and backup SPKI hashes.
* Crash reporting: local sanitized reporter by default. To use Crashlytics, add `google-services.json` + plugin in a private branch and update the Data Safety form.
* FCM: add `google-services.json`; server-side service account in secret manager.
* Play declarations: foreground service type `specialUse` justification (see `docs/store/google-play.md`), notification-listener and usage-access disclosures, Data Safety form.

## iOS
* `brew install xcodegen && cd ios && xcodegen generate`. Replace team id, bundle id, associated domains in `project.yml`.
* Enable capabilities: Push Notifications, In-App Purchase. Create subscription group & products in App Store Connect; product IDs via build setting.
* Upload APNs auth key to the backend secret store. Set App Store Server notifications URL (if used).
* Fill App Privacy ("Data Not Collected" unless the user opts in to sync).

## Release checklist
See `docs/PRODUCTION_READINESS.md`.
