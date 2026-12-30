# Architecture

## Overview

```
┌──────────────────────────┐        JSON over HTTP, Bearer JWT        ┌──────────────────────────────────────┐
│  React 18 + TypeScript   │ ───────────────────────────────────────▶ │  Spring Boot 3 backend (Java 17)     │
│  Vite, Bootstrap 5       │ ◀─────────────────────────────────────── │  Spring MVC · Data JPA · Security    │
│  Axios + Recharts        │                                          │  Bean Validation · springdoc         │
└──────────────────────────┘                                          └───────────────┬──────────────────────┘
        served by Vite (dev)                                                          │ JDBC
        or nginx (Docker)                                                             ▼
                                                                         ┌──────────────────────────┐
                                                                         │  MySQL 8 (Flyway schema) │
                                                                         └──────────────────────────┘
                                                                                      ▲
        ┌──────────────────────────────┐      HTTP GET health URL                     │
        │  HealthCheckScheduler        │ ─────────────────────────▶ monitored apps    │
        │  (Spring @Scheduled)         │      via HealthCheckService / RestClient     │
        └──────────────────────────────┘                                              │
                       │ records checks, evaluates rules, writes alerts ──────────────┘
```

The backend is a stateless REST API. All state is in MySQL. The frontend never calculates domain values itself: cards,
charts, tables and filters call the real endpoints, and only formatting (dates, numbers) happens in the browser.

## Backend layers

| Layer | Package | Responsibility |
|---|---|---|
| Entry point | `MonitoringApplication` | Bootstraps Spring, enables scheduling |
| Config | `config` | `JwtProperties` (`app.jwt.*`), `MonitoringProperties` (`app.monitoring.*`), `OpenApiConfig` (Bearer scheme), `HttpClientConfig` (RestClient with connect/read timeouts) |
| Security | `security` | `JwtService` (issue/parse HS256 tokens), `JwtAuthenticationFilter` (OncePerRequestFilter), `CustomUserDetailsService`, `SecurityConfig` (filter chain, CORS, 401/403 JSON handlers, `@EnableMethodSecurity`, `BCryptPasswordEncoder`) |
| Controllers | `controller` | HTTP mapping, validation (`@Valid`), pagination/sort parameter handling, `@PreAuthorize` on write actions. No business logic. |
| Services | `service` | Business logic and transactions. Entities are mapped to DTOs before leaving this layer. |
| Repositories | `repository` | Spring Data JPA interfaces with derived queries and JPQL. |
| Entities | `entity` | JPA mappings for the eight tables and small enums (`HealthStatus`, `LogLevel`, `RuleType`, `AlertStatus`). |
| DTO / Mapper | `dto`, `mapper` | Java records for requests and responses; `PageResponse<T>` is a stable pagination envelope; `DtoMapper` converts entities. |
| Errors | `exception` | `ApiException` (HTTP status + message) with `ResourceNotFoundException` (404) and `ConflictException` (409); `GlobalExceptionHandler` maps validation, bad JSON, auth, access denied, data integrity and unexpected errors to one `ErrorResponse` shape. |
| Utilities | `util` | `LatencyCalculator` (nearest-rank percentiles, average, max), `PageRequestFactory` (page/size limits, sort-field whitelist). |

## Request flow (example: `POST /api/services`)

1. `JwtAuthenticationFilter` reads `Authorization: Bearer <token>`, verifies the signature and expiry, and sets an
   `Authentication` with authority `ROLE_ADMIN` or `ROLE_VIEWER`.
2. `SecurityConfig` requires authentication for `/api/**` (except login, demo targets and OpenAPI docs).
3. `@PreAuthorize("hasRole('ADMIN')")` on the controller method rejects viewers with 403.
4. `@Valid` on `ServiceRequest` runs Bean Validation. A failure raises `MethodArgumentNotValidException`, which the
   global handler turns into `400` with `fieldErrors`.
5. `MonitoredServiceManager.create` checks the unique name (409 on conflict), applies defaults and saves the entity.
6. `DtoMapper.toServiceResponse` returns a DTO with HTTP 201.

`GlobalExceptionHandler` and the security entry point/access-denied handler produce the same JSON shape for errors,
so the frontend can display `message` or per-field messages consistently.

## Health-check flow

1. `HealthCheckScheduler.pollDueServices()` runs with a fixed delay (`app.monitoring.scheduler-delay-ms`, default
   15 s, first run after `app.monitoring.scheduler-initial-delay-ms`, default 10 s).
2. `dueServices(now)` selects enabled applications whose `lastCheckedAt` is null or older than their own
   `checkIntervalSeconds`.
3. For each due application, `HealthCheckService.checkOne(id)` runs in its own transaction (called through the Spring
   proxy so one failure does not roll back or stop the others):
   - `performCheck` sends `GET baseUrl + healthPath` using a `RestClient` with configured timeouts and measures elapsed
     time with `System.nanoTime()`.
   - Non-2xx or non-expected status → **DOWN** with the status code. Connection/read failure → **DOWN** with no status
     code and a truncated error message. Expected status and elapsed time above `slowThresholdMs` → **SLOW**.
     Otherwise **UP**.
   - The `CheckResult` row is saved, `lastStatus`, `lastCheckedAt` and `lastResponseTimeMs` are updated on the
     application, and `AlertService.evaluateAfterHealthCheck` evaluates enabled rules for that application.
4. `POST /api/services/{id}/check` calls the same `checkOne` method on demand.

The same code is used by the scheduler, the "Check now" button and tests.

## Alert evaluation

- **SERVICE_DOWN**: fires when a check result is DOWN. Metric value = HTTP status code (or 0 when there was no
  response). Severity comes from the rule.
- **LATENCY**: fires when a check result is SLOW *and* `responseTimeMs > thresholdValue`. Applies to health-check
  response time.
- **ERROR_RATE**: evaluated after each recorded metric. Loads metrics of the rule's window for the application and
  computes `errors * 100 / total`, where errors are samples with status ≥ 500. Fires when the rate is above the
  threshold.
- A rule with `service_id = NULL` applies to every application. A rule with a service applies only to that one.
- Before inserting, the service checks for an existing OPEN alert for the same rule and application triggered inside
  the rule's window. This prevents alert storms when a service stays down across several checks.
- `POST /api/alerts/{id}/acknowledge` sets status `ACKNOWLEDGED`, `acknowledgedAt` and `acknowledgedBy` (the JWT
  subject). Acknowledging again returns 409.

## Metrics and analytics

- Ingested metrics are stored one row per request sample. Latency statistics (average, p50, p95, max) are computed by
  `LatencyCalculator` using the nearest-rank method over the samples in the requested window.
- `GET /api/metrics/timeseries` buckets samples by 30 minutes (windows up to 12 h) or 60 minutes, fills empty buckets
  with zero, and returns average latency, request count and error count per bucket.
- `GET /api/analytics/requests` returns hourly buckets for a window with requests, errors and average latency.
- `GET /api/analytics/uptime` groups check results by UTC day and application. A check is available when the status is
  UP or SLOW. Days without checks are returned with `totalChecks = 0` and `uptimePercent = 0`.
- `GET /api/analytics/summary` combines service counts, metric summary, uptime over the window, error-group counts and
  alert counts.

## Error grouping

`ErrorEventService.fingerprint` builds `sha256(serviceId + "|" + lower(exceptionType) + "|" + normalizedMessage)` and
keeps the first 16 hex characters. `normalizeMessage` lowercases the text, replaces long hex ids and numbers with `#`
and collapses whitespace, so "Order 1001 failed" and "Order 2048 failed" land in the same group. The first report
inserts a row with count 1; later reports increment `occurrenceCount`, update `lastSeen` and refresh the stack snippet
(truncated to `app.monitoring.max-stack-trace-chars`, default 4000, with a `(truncated)` marker).

## Security model

- **Stateless**: no HTTP session; every request carries a Bearer token.
- **Roles**: `ADMIN` and `VIEWER`. Writes, check-now, ingestion endpoints and acknowledgement require `ADMIN`.
  Read endpoints require any authenticated user.
- **Passwords**: BCrypt. Demo accounts are created by the Flyway seed migration.
- **CORS**: explicit origins from `CORS_ALLOWED_ORIGINS`; GET/POST/PUT/PATCH/DELETE/OPTIONS allowed. In Docker the
  browser talks to nginx on the same origin, and nginx forwards the original `Host` header.
- **Input safety**: Bean Validation, a sort-field whitelist (unknown fields return 400 instead of a JPA error), page
  size maximum 100, JPQL queries with named parameters only.

## Frontend design

- `AuthContext` stores the JWT and `{username, role}` in `localStorage`. Axios adds the header on every request.
  A 401 on any call except login clears the session and redirects to `/login?expired=1`.
- `RequireAuth` wraps the `Layout` route. The sidebar hides write actions for `VIEWER`, and the API enforces the same
  rules.
- Pages own their filters, pagination and loading/error state with hooks (`useState`, `useEffect`, `useCallback`).
  Charts use Recharts (`BarChart`, `LineChart`, `AreaChart`, `ComposedChart`).
- API functions and TypeScript interfaces live in `src/api/`; base URL is empty by default so requests go to the same
  origin (`/api/...`) and are proxied by Vite (development) or nginx (Docker).
- Total polling: the dashboard refreshes every 30 s; other pages load on filter change and have explicit refresh or
  action buttons.

## Deployment view (Docker Compose)

| Service | Image / build | Ports | Notes |
|---|---|---|---|
| `mysql` | `mysql:8.0` | 3306 | Health check with `mysqladmin ping`; named volume `mysql_data` |
| `backend` | built from `backend/Dockerfile` (Maven build → Temurin 17 JRE) | 8080 | Waits for MySQL to be healthy; runs Flyway on start |
| `frontend` | built from `frontend/Dockerfile` (Node 20 build → nginx 1.27) | 3000 → 80 | Serves static files, proxies `/api/` to `backend:8080` |

## Design decisions and trade-offs

- **H2 in MySQL mode for integration tests** keeps `mvn test` self-contained. Migrations are tested against real MySQL
  by running the packaged jar.
- **Percentiles in Java** keep the SQL portable across MySQL and H2 and make the calculation unit-testable; the cost is
  memory use for large windows (documented limitation).
- **Explicit child deletion in services** makes delete behaviour identical on MySQL (where foreign keys cascade) and
  on H2 (where the generated schema does not cascade).
- **Demo targets inside the backend** (`/api/demo/ok`, `/api/demo/slow`, `/api/demo/fail`) let anyone see real UP, SLOW
  and DOWN checks and real alert firing without external systems. They are not special-cased in the monitor logic.
- **Lombok** removes entity boilerplate; DTOs are Java records.
