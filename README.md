# Cloud Application Monitoring Dashboard

A working application monitoring platform: a **Spring Boot 3 / Java 17** backend that checks the health of registered
applications, stores API latency, groups errors, ingests logs, evaluates alert rules and computes analytics — plus a
**React 18 + TypeScript + Vite** dashboard that reads all of this from the real REST API.

The dashboard login is protected with JWT. Data lives in **MySQL 8**, with schema, indexes, foreign keys and demo seed
data managed by **Flyway**. Docker Compose and a GitHub Actions CI workflow are included.

> **Demo data:** all seeded rows (`V2__demo_seed_data.sql`) are generated demo data for this project. They are not
> real production metrics, real client data or real deployments. The three seeded applications point at the backend's
> own `/api/demo/*` endpoints, so the scheduler performs real HTTP checks against them.

---

## Problem

Small teams often have logs in one place, metrics in another and no simple view of "is my application healthy right
now?". This project puts the basics in one place: availability checks, latency percentiles, grouped errors, a log
viewer, alerts with acknowledgement, and uptime/trend analytics — in a codebase that is easy to read and run locally.

## Features

- **Registered applications (CRUD):** name, base URL, health path, expected HTTP status, check interval, slow
  threshold, enabled flag. Search, pagination and sorting on the API and in the UI.
- **Health checks with a real scheduler:** a background job polls each enabled application on its own interval, calls
  `baseUrl + healthPath`, measures the response time and stores **UP / DOWN / SLOW** with status code and error detail.
  A "Check now" action runs a check on demand. Check history is paginated per application.
- **API response-time tracking:** ingest latency samples per endpoint (`POST /api/metrics`) and view request count,
  error rate, average, **p50**, **p95**, max, per-endpoint statistics, a slow-endpoint list and a bucketed time series.
- **Error monitoring:** report exceptions; errors are grouped by a fingerprint (application + exception type +
  message with numbers normalised). Each group keeps occurrence count, first seen, last seen and a stack trace snippet.
- **Log viewer:** ingest log lines and filter by application, level (TRACE…ERROR), time range and search text, with
  pagination and sorting.
- **Availability / uptime:** uptime percentage per application per day (a check counts as available when it is UP or
  SLOW, and unavailable when it is DOWN), computed from stored check results.
- **Alerts:** threshold rules for **LATENCY** (health-check response time above X ms), **ERROR_RATE** (share of 5xx
  responses in the window above Y percent) and **SERVICE_DOWN**. Rules create alert records with severity, an open
  alert feed, and an acknowledge action. Duplicate open alerts for the same rule and application are prevented within
  the rule's window.
- **Analytics:** dashboard cards (requests, error rate, average and p95 latency, uptime, open alerts), hourly request /
  error / latency trend, daily uptime trend per application, uptime summary and endpoint latency ranking.
- **Security:** Spring Security with stateless JWT, BCrypt passwords, two roles — `ADMIN` (full access, including
  acknowledgement) and `VIEWER` (read only). Bean Validation on all request bodies, a central exception handler that
  returns a consistent JSON error shape.
- **API docs:** springdoc OpenAPI at `/swagger-ui.html` and `/v3/api-docs`.

## Tech stack

| Layer | Tools |
|---|---|
| Backend | Java 17, Spring Boot 3.3.5, Spring MVC, Spring Data JPA / Hibernate, Spring Security (JWT with jjwt 0.12), Bean Validation, springdoc OpenAPI, Lombok |
| Database | MySQL 8.0, Flyway migrations (schema, indexes, foreign keys, demo seed data) |
| Build | Maven 3.9 |
| Tests | JUnit 5, Mockito, MockMvc integration tests on H2 (MySQL mode), a real local HTTP server for health-check tests |
| Frontend | React 18, TypeScript 5, Vite 5, React Router 6, Bootstrap 5, Axios, Recharts |
| Run | Docker Compose (MySQL + backend + nginx-served frontend), Dockerfiles, GitHub Actions CI |

## Architecture

```mermaid
flowchart LR
    subgraph Browser
        UI[React 18 + TypeScript dashboard<br/>Bootstrap, Axios, Recharts]
    end
    subgraph Backend["Spring Boot 3 backend"]
        SEC[Security filter chain<br/>JWT authentication + roles]
        CTRL[REST controllers<br/>/api/auth /api/services /api/metrics<br/>/api/errors /api/logs /api/alerts /api/analytics]
        SVC[Services<br/>registry, health checks, metrics,<br/>errors, logs, alerts, analytics]
        SCH[Scheduler<br/>polls due applications]
        HC[Health checker<br/>HTTP client with timeouts]
        REPO[Spring Data JPA repositories]
        EX[Global exception handler]
    end
    DB[(MySQL 8<br/>Flyway schema + seed)]
    TARGETS[Monitored applications<br/>health endpoints]

    UI -->|"HTTPS/HTTP JSON + Bearer JWT"| SEC --> CTRL --> SVC --> REPO --> DB
    SCH --> HC -->|"GET baseUrl + healthPath"| TARGETS
    SCH --> SVC
    HC --> SVC
    SVC --> ALERTS[Alert evaluator] --> REPO
    CTRL -.-> EX
```

More detail is in [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).

### Backend package layout

```
backend/src/main/java/com/vaibhav/monitoring
├── MonitoringApplication.java
├── config/        JwtProperties, MonitoringProperties, OpenApiConfig, HttpClientConfig
├── controller/    Auth, Service, Metric, Error, Log, Alert, Analytics, Demo
├── dto/           request/response records grouped per domain + PageResponse
├── entity/        AppUser, MonitoredService, CheckResult, ApiMetric, ErrorEvent, ServiceLog, AlertRule, Alert
├── exception/     ApiException, ResourceNotFoundException, ConflictException, ErrorResponse, GlobalExceptionHandler
├── mapper/        DtoMapper (entity -> DTO)
├── repository/    Spring Data JPA repositories with JPQL queries
├── security/      JwtService, JwtAuthenticationFilter, CustomUserDetailsService, SecurityConfig
├── service/       AuthService, MonitoredServiceManager, HealthCheckService, HealthCheckScheduler,
│                  MetricService, ErrorEventService, LogService, AlertService, AnalyticsService
└── util/          LatencyCalculator (percentiles), PageRequestFactory (safe sort whitelist)
```

### Frontend structure

```
frontend/src
├── api/           axios client (JWT interceptor), typed API functions, TypeScript types
├── auth/          AuthContext (token + user in localStorage)
├── components/    Layout (sidebar), StatusBadge, StatCard, Pagination, loading/error/empty helpers
├── pages/         Login, Dashboard, Applications, Latency, Errors, Logs, Alerts, Analytics
└── utils/         date and number formatting
```

## Database design

Eight tables, all InnoDB with foreign keys and indexes on the query paths. Full column list, indexes and
relationships are in [docs/DATABASE.md](docs/DATABASE.md).

| Table | Purpose | Key relationships / indexes |
|---|---|---|
| `app_users` | Login accounts with BCrypt hash and role | unique `username` |
| `monitored_services` | Registered applications and last known status | unique `name` |
| `check_results` | One row per health check (status, HTTP code, response time) | FK `service_id` → `monitored_services`, index `(service_id, checked_at)`, `(checked_at)` |
| `api_metrics` | One row per recorded API request (endpoint, method, status, latency) | FK `service_id`, indexes `(service_id, recorded_at)`, `(service_id, endpoint, recorded_at)` |
| `error_events` | Grouped errors with fingerprint, count, first/last seen, stack snippet | FK `service_id`, unique `(service_id, fingerprint)` |
| `service_logs` | Ingested log lines | FK `service_id`, indexes `(service_id, logged_at)`, `(level, logged_at)` |
| `alert_rules` | Threshold rules (`LATENCY`, `ERROR_RATE`, `SERVICE_DOWN`) | FK `service_id` (nullable = all applications), unique `name` |
| `alerts` | Alert history with status OPEN / ACKNOWLEDGED | FK `rule_id`, FK `service_id`, index `(status, triggered_at)` |

Migrations: `V1__core_schema.sql` (tables, constraints, indexes) and `V2__demo_seed_data.sql` (demo accounts,
applications, 7 days of hourly check results, request metrics, error groups, log lines, rules and alerts).

## API endpoints

Base URL: `http://localhost:8080`. Full request/response examples are in [docs/API.md](docs/API.md).
All endpoints except `POST /api/auth/login`, `/api/demo/*` and the OpenAPI docs need `Authorization: Bearer <token>`.

| Method | Path | Role | Description |
|---|---|---|---|
| POST | `/api/auth/login` | public | Log in, receive JWT |
| GET | `/api/auth/me` | any | Current user |
| GET | `/api/services` | any | List applications (`q`, `enabled`, `page`, `size`, `sort`, `direction`) |
| GET | `/api/services/all` | any | All applications (for dropdowns) |
| GET | `/api/services/{id}` | any | One application |
| POST | `/api/services` | ADMIN | Register an application |
| PUT | `/api/services/{id}` | ADMIN | Update an application |
| DELETE | `/api/services/{id}` | ADMIN | Delete an application and its data |
| POST | `/api/services/{id}/check` | ADMIN | Run a health check now |
| GET | `/api/services/{id}/checks` | any | Paginated check history |
| POST | `/api/metrics` | ADMIN | Record one API request metric |
| GET | `/api/metrics/summary` | any | Requests, errors, error rate, avg, p50, p95, max (`serviceId`, `hours`) |
| GET | `/api/metrics/endpoint-stats` | any | Latency statistics per endpoint |
| GET | `/api/metrics/slow-endpoints` | any | Endpoints at or above a latency threshold (`thresholdMs`) |
| GET | `/api/metrics/timeseries` | any | Bucketed average latency series (`endpoint`, `bucketMinutes`) |
| GET | `/api/metrics/endpoints` | any | Distinct endpoint names |
| GET | `/api/metrics/recent` | any | Recent request samples |
| POST | `/api/errors` | ADMIN | Report an error (grouped by fingerprint) |
| GET | `/api/errors` | any | Search error groups (`serviceId`, `minOccurrences`, `from`, `q`, paging, sort) |
| GET | `/api/errors/{id}` | any | One error group |
| POST | `/api/logs` | ADMIN | Ingest a log line |
| GET | `/api/logs` | any | Search logs (`serviceId`, `level`, `from`, `to`, `q`, paging, sort) |
| GET | `/api/alerts` | any | Alert feed (`status`, `serviceId`, paging, sort) |
| GET | `/api/alerts/recent` | any | Ten latest alerts |
| POST | `/api/alerts/{id}/acknowledge` | ADMIN | Acknowledge an open alert |
| GET | `/api/alert-rules` | any | List rules |
| POST | `/api/alert-rules` | ADMIN | Create rule |
| PUT | `/api/alert-rules/{id}` | ADMIN | Update rule |
| DELETE | `/api/alert-rules/{id}` | ADMIN | Delete rule and its alerts |
| GET | `/api/analytics/summary` | any | Dashboard cards for a time window (`hours`) |
| GET | `/api/analytics/uptime` | any | Uptime per application per day (`days`) |
| GET | `/api/analytics/requests` | any | Hourly requests, errors and average latency (`hours`) |
| POST | `/api/demo/slow?delayMs=` | public | Demo target that responds slowly (used to produce a SLOW check) |
| GET | `/api/demo/ok`, `/api/demo/fail` | public | Demo targets for UP and DOWN checks |

Errors use one JSON shape: `{ timestamp, status, error, message, path, fieldErrors }`. For example, invalid input
returns `400` with `fieldErrors`, a duplicate application name returns `409`, a missing record returns `404`.

## Security

- Stateless JWT (HS256, secret from `JWT_SECRET`, default expiry 120 minutes). The token carries the username and role.
- Passwords are stored as BCrypt hashes. `CustomUserDetailsService` loads users from `app_users`.
- `JwtAuthenticationFilter` validates the token on every request and sets the authentication with `ROLE_<role>`.
- Method security (`@PreAuthorize`) limits write operations to `ADMIN`. `VIEWER` can read everything but cannot
  create, update, delete, run checks, receive ingested data or acknowledge alerts. The UI hides or disables write
  actions for viewers and the API still enforces the rule (403).
- CORS allows only the origins in `CORS_ALLOWED_ORIGINS`. CSRF is disabled because the API is token based and stateless.
- Validation: Bean Validation on request DTOs; page size capped at 100; sort fields restricted to a whitelist.
- Secrets live in `.env` (gitignored); `.env.example` documents every variable. No secrets are in the repository.

Demo accounts (seed data only): `admin` / `admin123` (ADMIN) and `viewer` / `viewer123` (VIEWER).

## Requirements

- Java 17 and Maven 3.9+
- Node.js 20+ and npm
- MySQL 8.0 (or Docker with Docker Compose)

## Environment configuration

Copy `.env.example` to `.env` and adjust values. Backend variables are read by Spring Boot:

| Variable | Default | Meaning |
|---|---|---|
| `DB_URL` | `jdbc:mysql://localhost:3306/monitoring?...` | JDBC URL |
| `DB_USERNAME` / `DB_PASSWORD` | `monitor` / `monitor_pw` | Database user (change for real use) |
| `SERVER_PORT` | `8080` | Backend HTTP port |
| `JWT_SECRET` | dev default in `application.yml` | HMAC key, at least 32 bytes |
| `JWT_EXPIRATION_MINUTES` | `120` | Token lifetime |
| `MONITOR_INTERVAL_MS` | `15000` | How often the scheduler looks for due applications |
| `MONITOR_CONNECT_TIMEOUT_MS` / `MONITOR_READ_TIMEOUT_MS` | `2000` / `3000` | Health-check HTTP timeouts |
| `CORS_ALLOWED_ORIGINS` | `http://localhost:5173,http://localhost:3000,http://localhost:8081` | Comma-separated allowed browser origins |

Frontend (build time, optional): `VITE_API_BASE_URL` (empty = same origin, recommended). Dev server proxy target:
`VITE_PROXY_TARGET` (default `http://localhost:8080`).

## Local setup

### 1. Database

With MySQL 8 running locally, create the database and user:

```sql
CREATE DATABASE monitoring CHARACTER SET utf8mb4;
CREATE USER 'monitor'@'%' IDENTIFIED BY 'monitor_pw';
GRANT ALL PRIVILEGES ON monitoring.* TO 'monitor'@'%';
FLUSH PRIVILEGES;
```

Flyway creates all tables and demo data automatically on backend start.

### 2. Backend

```bash
cd backend
export DB_URL="jdbc:mysql://localhost:3306/monitoring?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC"
export DB_USERNAME=monitor DB_PASSWORD=monitor_pw
export JWT_SECRET="$(openssl rand -base64 48)"
mvn spring-boot:run
```

The API starts on `http://localhost:8080`; Swagger UI is at `http://localhost:8080/swagger-ui.html`.
The scheduler begins checking the seeded demo applications about 10 seconds after start:
`payments-api` → UP, `orders-service` → SLOW (built-in 900 ms delay), `notifications-worker` → DOWN (503).

### 3. Frontend

```bash
cd frontend
npm install
npm run dev
```

Open `http://localhost:5173`, sign in with `admin` / `admin123`. Vite proxies `/api` to `http://localhost:8080`.

## Docker run

```bash
cp .env.example .env
# edit .env: set a real JWT_SECRET, DB_PASSWORD and MYSQL_ROOT_PASSWORD
docker compose up --build
```

- Dashboard: `http://localhost:3000` (nginx serves the built React app and proxies `/api` to the backend container)
- API: `http://localhost:8080`
- MySQL: `localhost:3306` (data persisted in the `mysql_data` volume)

Stop with `docker compose down` (add `-v` to delete the database volume).

## Testing

### Backend — `mvn test` in `backend/`

Result on this machine: **48 tests, 0 failures, 0 errors** (41 unit + 7 integration).

| Test class | What it covers |
|---|---|
| `LatencyCalculatorTest` (5) | nearest-rank percentile (p50/p95), average, max, invalid input |
| `JwtServiceTest` (4) | token claims, tampered/garbage tokens, wrong key, short secret rejected |
| `ErrorEventServiceTest` (4) | fingerprint grouping ignores numbers and whitespace, count increment, stack truncation |
| `AlertServiceTest` (9) | DOWN/latency/error-rate rules fire, wrong-service rule skipped, duplicate open alert suppressed, acknowledge + conflict, unknown service |
| `HealthCheckServiceTest` (5) | real local HTTP server: UP, DOWN (503), SLOW (delayed response), unreachable host, check persistence + alert evaluation |
| `MetricServiceTest` (6) | summary counts/percentiles/error rate, endpoint aggregation, slow list, recording triggers rules, time-series buckets |
| `MonitoredServiceManagerTest` (4) | defaults, URL normalisation, duplicate name conflict, partial update, not found |
| `PageRequestFactoryTest` (4) | sort whitelist, paging limits, invalid direction |
| `MonitoringApiIntegrationTest` (7) | full Spring Boot context + MockMvc: login and bad credentials, 401/403, viewer restrictions, validation errors, create/update/delete, UP/SLOW/DOWN checks, alert firing and duplicate suppression, acknowledge, error grouping, log filters/pagination/sorting, metric aggregation, analytics summary/uptime/requests |

Integration tests use an H2 database in MySQL mode so they need no external service; they are skipped from nothing and
run in CI. Flyway migrations are validated separately by starting the app against real MySQL 8.

### Frontend

```bash
cd frontend
npm run build     # tsc -b && vite build
```

Result: TypeScript check passes and Vite builds `dist/` (≈ 721 kB JS, 235 kB CSS before gzip).

### End-to-end check against real MySQL 8

The backend was started against MySQL 8.0.40, Flyway applied both migrations, and the running API was exercised over
HTTP: login (admin and viewer), wrong password (401), blank input (400), missing token (401), viewer write (403),
create application, duplicate name (409), invalid application (400), check now for UP / SLOW / DOWN, alert firing,
acknowledge + second acknowledge (409), error reporting and grouping, logs filter/paging/sort, invalid sort (400),
metrics summary with p50/p95, error-rate alert, slow endpoints, time series, analytics summary/requests/uptime, and
delete with child records. The dashboard was driven in a browser: sign-in with a wrong password shows an inline
error, then the real dashboard loads with live API data; Applications, Latency, Errors, Logs, Alerts (acknowledge)
and Analytics pages were exercised and screenshotted.

## Screenshots

All screenshots are captured from the running application (backend on MySQL 8, Vite dev server, demo seed data).

| | |
|---|---|
| ![Login](docs/screenshots/01-login.png) **Login** | ![Dashboard](docs/screenshots/02-dashboard.png) **Dashboard** |
| ![Applications](docs/screenshots/03-applications.png) **Applications** | ![Check history](docs/screenshots/04-check-history.png) **Health check history** |
| ![Latency](docs/screenshots/05-latency.png) **API latency** | ![Latency tables](docs/screenshots/05b-latency-tables.png) **Endpoint latency and slow endpoints** |
| ![Errors](docs/screenshots/06-errors.png) **Error groups** | ![Error detail](docs/screenshots/07-error-detail.png) **Error detail with stack snippet** |
| ![Logs](docs/screenshots/08-logs.png) **Log viewer (ERROR filter)** | ![Alerts](docs/screenshots/10-alerts.png) **Alert feed** |
| ![Alert rules](docs/screenshots/12-alert-rules.png) **Alert rules** | ![Rule form](docs/screenshots/13-rule-form.png) **Create rule form** |
| ![Analytics](docs/screenshots/09-analytics.png) **Analytics** | ![Analytics tables](docs/screenshots/09b-analytics-tables.png) **Uptime summary and endpoint ranking** |

## Known limitations

- **Latency percentiles are computed in Java** from the samples in the selected window (up to 720 hours). This is
  accurate for the demo scale but loads all rows of the window into memory; a production system would push
  percentiles or histograms into the database or a metrics store.
- **One backend instance:** the scheduler runs inside the application. Multiple replicas would each poll applications
  unless a lock (for example a database lock or leader election) is added. There is no distributed scheduler.
- **Health checks are HTTP GET only.** There is no TCP, certificate, or custom header/authentication support for
  monitored endpoints, and responses are read but not inspected beyond the status code and response time.
- **Alert rules are evaluated synchronously** when a check or metric arrives; there is no notification channel (email,
  Slack, paging) — alerts only appear in the feed and must be acknowledged by an admin. Deduplication suppresses a new
  open alert for the same rule and application inside the rule window.
- **Error rate** counts HTTP 5xx responses in ingested metrics. Errors reported through `/api/errors` do not influence
  the error-rate rule.
- **Log ingestion is a REST endpoint**, not a file/agent shipper. The UI has no live tail or export.
- **Uptime** treats SLOW as available and DOWN as unavailable, and days are UTC days. There is no maintenance-window
  or SLA configuration.
- **Authentication:** users are seeded by migration and there is no user-management API, refresh token, or password
  reset. Change `JWT_SECRET` and the demo passwords before any shared deployment.
- **Frontend bundle size:** the single JS bundle is about 720 kB (205 kB gzip) because Recharts and Bootstrap are
  imported globally; route-level code splitting was not added.
- **Demo seed data** is time-relative at migration time. If the database is old, the "last 24 hours" windows show
  fewer seeded metrics; the built-in demo applications keep producing fresh checks while the backend runs.

## Project docs

- [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) — components, request flow, health-check and alert flows, design choices
- [docs/API.md](docs/API.md) — endpoints, parameters, request/response examples, error format
- [docs/DATABASE.md](docs/DATABASE.md) — ER diagram, table definitions, indexes, seed data notes
