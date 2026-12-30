# Database Design

Database: **MySQL 8.0**, schema `monitoring`, character set `utf8mb4`, engine InnoDB for every table.
Schema and seed data are versioned with Flyway:

- `backend/src/main/resources/db/migration/V1__core_schema.sql` — tables, primary keys, unique constraints, foreign
  keys, indexes, full-text index on log messages.
- `backend/src/main/resources/db/migration/V2__demo_seed_data.sql` — demo accounts, applications, 7 days of check
  results, request metrics, error groups, log lines, alert rules and alert history.

> All rows from `V2` are **demo seed data** for local use. They are not real production data.

## ER diagram

```mermaid
erDiagram
    APP_USERS {
        bigint id PK
        varchar username UK
        varchar password_hash
        varchar role
        timestamp created_at
    }
    MONITORED_SERVICES {
        bigint id PK
        varchar name UK
        varchar base_url
        varchar health_path
        int check_interval_seconds
        int slow_threshold_ms
        int expected_status
        boolean enabled
        varchar last_status
        timestamp last_checked_at
        int last_response_time_ms
        timestamp created_at
        timestamp updated_at
    }
    CHECK_RESULTS {
        bigint id PK
        bigint service_id FK
        varchar status
        int status_code
        int response_time_ms
        varchar error_message
        timestamp checked_at
    }
    API_METRICS {
        bigint id PK
        bigint service_id FK
        varchar endpoint
        varchar method
        int status_code
        int response_time_ms
        timestamp recorded_at
    }
    ERROR_EVENTS {
        bigint id PK
        bigint service_id FK
        varchar fingerprint
        varchar exception_type
        varchar message
        text stack_trace_snippet
        int occurrence_count
        timestamp first_seen
        timestamp last_seen
    }
    SERVICE_LOGS {
        bigint id PK
        bigint service_id FK
        varchar level
        varchar logger_name
        varchar message
        timestamp logged_at
    }
    ALERT_RULES {
        bigint id PK
        varchar name UK
        bigint service_id FK "nullable"
        varchar rule_type
        double threshold_value
        int window_minutes
        varchar severity
        boolean enabled
        timestamp created_at
    }
    ALERTS {
        bigint id PK
        bigint rule_id FK
        bigint service_id FK "nullable"
        varchar message
        double metric_value
        varchar severity
        varchar status
        timestamp triggered_at
        timestamp acknowledged_at
        varchar acknowledged_by
    }

    MONITORED_SERVICES ||--o{ CHECK_RESULTS : "has"
    MONITORED_SERVICES ||--o{ API_METRICS : "has"
    MONITORED_SERVICES ||--o{ ERROR_EVENTS : "has"
    MONITORED_SERVICES ||--o{ SERVICE_LOGS : "has"
    MONITORED_SERVICES ||--o{ ALERT_RULES : "targets (optional)"
    MONITORED_SERVICES ||--o{ ALERTS : "concerns (optional)"
    ALERT_RULES ||--o{ ALERTS : "creates"
```

`APP_USERS` is independent of the monitoring tables: authentication only needs the username, BCrypt hash and role.

## Tables

### `app_users`

| Column | Type | Notes |
|---|---|---|
| `id` | BIGINT AUTO_INCREMENT | Primary key |
| `username` | VARCHAR(60) | Unique (`uk_app_users_username`) |
| `password_hash` | VARCHAR(100) | BCrypt hash |
| `role` | VARCHAR(20) | `ADMIN` or `VIEWER` |
| `created_at` | TIMESTAMP | Default `CURRENT_TIMESTAMP` |

### `monitored_services`

| Column | Type | Notes |
|---|---|---|
| `id` | BIGINT AUTO_INCREMENT | Primary key |
| `name` | VARCHAR(100) | Unique (`uk_monitored_services_name`), matched case-insensitively by the service layer |
| `base_url` | VARCHAR(500) | `http://` or `https://` origin, trailing slash removed |
| `health_path` | VARCHAR(255) | Starts with `/`; the checker calls `base_url + health_path` |
| `check_interval_seconds` | INT | Scheduler interval per application (10..86400) |
| `slow_threshold_ms` | INT | Response times above this make a check SLOW (50..60000) |
| `expected_status` | INT | HTTP status that counts as healthy (default 200) |
| `enabled` | BOOLEAN | Disabled applications are not polled |
| `last_status` | VARCHAR(10) | Last `UP` / `DOWN` / `SLOW`, updated after every check |
| `last_checked_at` | TIMESTAMP | Used by the scheduler to find due applications |
| `last_response_time_ms` | INT | Last measured response time |
| `created_at`, `updated_at` | TIMESTAMP | Audit columns |

### `check_results`

One row per health check.

| Column | Type | Notes |
|---|---|---|
| `id` | BIGINT AUTO_INCREMENT | Primary key |
| `service_id` | BIGINT | FK → `monitored_services(id)` `ON DELETE CASCADE` |
| `status` | VARCHAR(10) | `UP`, `DOWN`, `SLOW` |
| `status_code` | INT | HTTP status, `NULL` when no response arrived |
| `response_time_ms` | INT | Measured latency in milliseconds |
| `error_message` | VARCHAR(500) | Reason for DOWN/SLOW, `NULL` for UP |
| `checked_at` | TIMESTAMP | Default current time; written by the checker |

Indexes: `idx_check_results_service_time (service_id, checked_at)` for history and per-day uptime;
`idx_check_results_time (checked_at)` for window queries.

### `api_metrics`

One row per recorded API request sample.

| Column | Type | Notes |
|---|---|---|
| `id` | BIGINT AUTO_INCREMENT | Primary key |
| `service_id` | BIGINT | FK → `monitored_services(id)` `ON DELETE CASCADE` |
| `endpoint` | VARCHAR(255) | Normalised path, e.g. `/api/payments` |
| `method` | VARCHAR(10) | HTTP method, upper case, default `GET` |
| `status_code` | INT | HTTP status of the recorded request |
| `response_time_ms` | INT | Latency in milliseconds |
| `recorded_at` | TIMESTAMP | Default current time |

Indexes: `idx_api_metrics_service_time (service_id, recorded_at)`, `idx_api_metrics_endpoint (service_id, endpoint,
recorded_at)` for per-endpoint statistics, `idx_api_metrics_recorded_at (recorded_at)` for cross-service windows.

### `error_events`

Grouped errors: one row per (application, fingerprint).

| Column | Type | Notes |
|---|---|---|
| `id` | BIGINT AUTO_INCREMENT | Primary key |
| `service_id` | BIGINT | FK → `monitored_services(id)` `ON DELETE CASCADE` |
| `fingerprint` | VARCHAR(64) | First 16 hex chars of SHA-256 of `serviceId|exceptionType|normalized message` |
| `exception_type` | VARCHAR(255) | e.g. `java.net.ConnectException` |
| `message` | VARCHAR(1000) | Latest message of the group |
| `stack_trace_snippet` | TEXT | Truncated stack trace (default 4000 chars) |
| `occurrence_count` | INT | Number of reports in this group |
| `first_seen`, `last_seen` | TIMESTAMP | First and latest report times |

Constraints and indexes: `uk_error_events_fingerprint (service_id, fingerprint)` guarantees one group per fingerprint
per application; `idx_error_events_service_seen (service_id, last_seen)` and `idx_error_events_seen (last_seen)` support
filtered listings.

### `service_logs`

| Column | Type | Notes |
|---|---|---|
| `id` | BIGINT AUTO_INCREMENT | Primary key |
| `service_id` | BIGINT | FK → `monitored_services(id)` `ON DELETE CASCADE` |
| `level` | VARCHAR(10) | `TRACE`, `DEBUG`, `INFO`, `WARN`, `ERROR` |
| `logger_name` | VARCHAR(150) | Default `app` |
| `message` | VARCHAR(2000) | Log text |
| `logged_at` | TIMESTAMP | Event time (default current time) |

Indexes: `idx_service_logs_service_time (service_id, logged_at)`, `idx_service_logs_level_time (level, logged_at)`,
`idx_service_logs_logged_at (logged_at)`, and `FULLTEXT ft_service_logs_message (message)` for MySQL full-text search
(the API currently filters with `LIKE` so the same query works on H2 in tests).

### `alert_rules`

| Column | Type | Notes |
|---|---|---|
| `id` | BIGINT AUTO_INCREMENT | Primary key |
| `name` | VARCHAR(120) | Unique (`uk_alert_rules_name`) |
| `service_id` | BIGINT NULL | FK → `monitored_services(id)` `ON DELETE CASCADE`; `NULL` = all applications |
| `rule_type` | VARCHAR(20) | `LATENCY`, `ERROR_RATE`, `SERVICE_DOWN` |
| `threshold_value` | DOUBLE | Milliseconds for LATENCY, percent for ERROR_RATE, ignored for SERVICE_DOWN |
| `window_minutes` | INT | ERROR_RATE evaluation window and duplicate-alert suppression window |
| `severity` | VARCHAR(10) | `INFO`, `WARNING`, `CRITICAL` |
| `enabled` | BOOLEAN | Disabled rules are ignored by the evaluator |
| `created_at` | TIMESTAMP | |

Index: `idx_alert_rules_type (rule_type, enabled)`.

### `alerts`

| Column | Type | Notes |
|---|---|---|
| `id` | BIGINT AUTO_INCREMENT | Primary key |
| `rule_id` | BIGINT | FK → `alert_rules(id)` `ON DELETE CASCADE` |
| `service_id` | BIGINT NULL | FK → `monitored_services(id)` `ON DELETE CASCADE` |
| `message` | VARCHAR(500) | Human-readable description with value and threshold |
| `metric_value` | DOUBLE | Status code, response time or error rate that caused the alert |
| `severity` | VARCHAR(10) | Copied from the rule at trigger time |
| `status` | VARCHAR(15) | `OPEN` or `ACKNOWLEDGED` |
| `triggered_at` | TIMESTAMP | |
| `acknowledged_at` | TIMESTAMP NULL | Set on acknowledgement |
| `acknowledged_by` | VARCHAR(60) NULL | Username of the acknowledging admin |

Indexes: `idx_alerts_status_time (status, triggered_at)` for the alert feed,
`idx_alerts_rule_service (rule_id, service_id, triggered_at)` for duplicate suppression.

## Availability (uptime) calculation

Uptime is derived, not stored:

- Daily: for each UTC day and application, `uptimePercent = (upChecks + slowChecks) * 100 / totalChecks`.
  DOWN checks are unavailable. Days without checks report `totalChecks = 0` and `uptimePercent = 0`.
- Window: `GET /api/analytics/summary?hours=` uses `(checks not DOWN) * 100 / all checks` in the window.
- Per-application overall: weighted by checks across the requested days.

Computing from `check_results` keeps history consistent when checks are added or applications are deleted.

## Seed data summary (`V2__demo_seed_data.sql`)

| Data | Rows | Notes |
|---|---|---|
| Users | 2 | `admin` / `admin123` (ADMIN), `viewer` / `viewer123` (VIEWER); BCrypt hashes |
| Applications | 3 | `payments-api` → `/api/demo/ok` (expected UP), `orders-service` → `/api/demo/slow?delayMs=900` (SLOW, threshold 700 ms), `notifications-worker` → `/api/demo/fail` (DOWN, 503). All use base URL `http://localhost:8080` |
| Check results | 504 | 3 applications × 168 hourly checks over 7 days, generated with a recursive CTE |
| API metrics | 540 | 3 applications × 3 endpoints × 60 two-hour slots over 5 days |
| Error events | 4 | Timeouts, NullPointerException, ConnectException with stack snippets and counts |
| Service logs | 240 | Mixed levels over 3 days |
| Alert rules | 4 | Payments latency 500 ms (enabled), error rate 5% (enabled), service down (enabled), orders latency 1000 ms (disabled) |
| Alerts | 3 | Two OPEN, one ACKNOWLEDGED |

Because base URLs point to the backend's own demo endpoints, the scheduler keeps producing real UP/SLOW/DOWN checks
for these applications while the backend runs, and the service-down rule produces real alerts that can be
acknowledged from the dashboard.

## Operational notes

- Flyway runs automatically at backend start (`spring.flyway.enabled=true`). The JPA setting is `ddl-auto: validate`,
  so Hibernate checks entity mappings against the migrated schema and never changes it.
- `TIMESTAMP` columns are stored in UTC; the JDBC connection sets `serverTimezone=UTC` and Hibernate uses `UTC`.
- Deleting an application or a rule removes dependent rows. Foreign keys cascade in MySQL, and the service layer also
  deletes children explicitly so the behaviour is the same on the H2 test database.
- Backup/restore is a standard `mysqldump monitoring`; demo data can be regenerated by dropping the schema and
  restarting the backend.
