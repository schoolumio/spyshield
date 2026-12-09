# Production Readiness Checklist

Legend: ✅ done in repo & verified here · 🟡 implemented, needs external verification · ⬜ must be done by the operator

## Product honesty
- ✅ No "safe/protected from all spying" wording; CLEAR copy states its limits (unit-tested explainer).
- ✅ Android 15+ screen-record scope documented in UI and docs.
- ✅ No accessibility service, no overlay, no mic/camera/SMS/contacts permission (manifest verified).
## Security
- ✅ Secrets only via env; gitleaks in CI.
- ✅ Refresh rotation + reuse detection; rate limits; helmet; audit log with hashed IP.
- ✅ Encrypted local DB; tokens in Keystore/Keychain.
- 🟡 TLS pinning: mechanism done; ⬜ supply real SPKI pins (build refuses empty pins for `prod` is **not** enforced yet — verify before release).
- ⬜ Independent penetration test; ⬜ JWT key rotation procedure (see Deployment).
- ⬜ WAF / DDoS protection at the edge.
## Privacy & compliance (Nigeria NDPA 2023)
- ✅ Consent records, export, delete (cascade), default-off sharing, minimal data.
- ⬜ Replace placeholders in `docs/legal/*` (company name, DPO, address, contact); lawyer review; ⬜ register with the NDPC as a Data Controller/Processor of Major Importance if thresholds apply; ⬜ DPIA; ⬜ cross-border transfer assessment for the hosting region and LLM provider.
## Quality
- ✅ Engine tests (Kotlin 31, Swift 19), Android 32, backend 53 — all passing at last run.
- ⬜ Instrumented Android tests on device matrix; ⬜ iOS app build/test on Xcode; ⬜ manual per-classification test on real devices; ⬜ accessibility (TalkBack/VoiceOver) pass; ⬜ localization (UI strings currently literals).
## Billing / push / AI
- 🟡 Play & Apple verification (fixture-tested only) → run sandbox purchases, refunds, grace period, restore.
- 🟡 FCM/APNs delivery; 🟡 assistant provider; load/abuse test of assistant quotas.
## Operations
- ✅ Health/ready/metrics, Dockerfile, k8s reference, CI workflows (not yet executed on GitHub).
- ⬜ Monitoring/alerting, backups & restore drill, incident response runbook, on-call.
## Store
- ⬜ Replace placeholder URLs (`spyshield.example`), product IDs, support email; screenshots; Data Safety/App Privacy forms; permission declarations.
