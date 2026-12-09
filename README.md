# SpyShield AI — Know when your privacy may be at risk
Honest, on-device privacy-risk indicators for Android and iOS, with an optional freemium backend.

| Path | What |
|---|---|
| `android/` | Kotlin/Compose app + `detection-core` pure-JVM engine |
| `ios/` | `SpyShieldCore` Swift package + SwiftUI app (XcodeGen `project.yml`) |
| `backend/` | NestJS + PostgreSQL + Redis API (`docs/openapi.json`) |
| `docs/` | Architecture, feature support & test matrix, deployment, production readiness, legal templates, store listings |
| `.github/workflows` | CI (Android, backend, iOS), signed release, security scans |

**Read first:** `docs/ARCHITECTURE.md`, `docs/FEATURE_SUPPORT.md` (what is unsupported/partial and what is verified).

Run tests: `cd android && gradle :detection-core:test :app:testDevDebugUnitTest` · `cd backend && npm ci && npm test` (needs Postgres, see `.env.example`) · `cd ios/SpyShieldCore && swift test`.
