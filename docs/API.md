# API Reference

Base URL: `http://localhost:8080` (local) or `http://localhost:3000/api` through the Docker frontend proxy.

Interactive documentation: `GET /swagger-ui.html` (UI) and `GET /v3/api-docs` (OpenAPI 3 JSON).

## Conventions

- JSON request and response bodies (`Content-Type: application/json`).
- Protected endpoints need `Authorization: Bearer <jwt>`. Obtain a token from `POST /api/auth/login`.
- Roles: `ADMIN` can call every endpoint. `VIEWER` can call read endpoints only; other calls return `403`.
- Timestamps are ISO-8601 UTC instants, e.g. `2026-12-30T05:58:20.123Z`.
- Pageable endpoints accept `page` (0-based, default 0), `size` (default 10 or 25 depending on endpoint, max 100),
  `sort` (whitelisted field) and `direction` (`asc` / `desc`).
- Paginated responses use this envelope:

```json
{
  "content": [],
  "page": 0,
  "size": 10,
  "totalElements": 3,
  "totalPages": 1,
  "first": true,
  "last": true,
  "sort": "name: ASC"
}
```

- Error responses use one shape:

```json
{
  "timestamp": "2026-12-30T05:59:01.120Z",
  "status": 400,
  "error": "Bad Request",
  "message": "Request validation failed",
  "path": "/api/services",
  "fieldErrors": {
    "baseUrl": "baseUrl must start with http:// or https://",
    "name": "name is required"
  }
}
```

| Status | When |
|---|---|
| 200 / 201 / 204 | Success / created / deleted |
| 400 | Validation failure, invalid enum value, bad sort field, page size out of range, bad `hours`/`days` |
| 401 | Missing, malformed, expired or tampered token; wrong username or password |
| 403 | Authenticated but role is not allowed (for example VIEWER on a write endpoint) |
| 404 | Unknown application, alert, rule, error group, user, or unknown route |
| 409 | Duplicate application name / rule name, alert already acknowledged, data conflict |
| 500 | Unexpected error (logged with stack trace on the server) |

## Authentication

### `POST /api/auth/login` — public

Request:

```json
{ "username": "admin", "password": "admin123" }
```

Response `200`:

```json
{
  "token": "eyJhbGciOiJIUzI1NiJ9...",
  "tokenType": "Bearer",
  "expiresInSeconds": 7200,
  "username": "admin",
  "role": "ADMIN"
}
```

`401` with `message: "Invalid username or password"` on bad credentials. `400` with `fieldErrors` when username or
password is blank.

### `GET /api/auth/me`

Response `200`: `{ "id": 1, "username": "admin", "role": "ADMIN" }`

## Monitored services

Resource shape:

```json
{
  "id": 1,
  "name": "payments-api",
  "baseUrl": "http://localhost:8080",
  "healthPath": "/api/demo/ok",
  "checkIntervalSeconds": 60,
  "slowThresholdMs": 800,
  "expectedStatus": 200,
  "enabled": true,
  "lastStatus": "UP",
  "lastCheckedAt": "2026-12-30T05:58:20Z",
  "lastResponseTimeMs": 12,
  "createdAt": "2026-12-30T05:58:00Z",
  "updatedAt": "2026-12-30T05:58:20Z"
}
```

`lastStatus` is `UP`, `DOWN`, `SLOW` or absent when never checked.

### `GET /api/services`

Query: `q` (matches name or base URL, case-insensitive), `enabled` (`true`/`false`), `page`, `size`, `sort`
(`name`, `lastStatus`, `lastCheckedAt`, `lastResponseTimeMs`, `createdAt`, `updatedAt`), `direction`. Default sort:
`name asc`. Returns a page of services.

### `GET /api/services/all`

Returns every service sorted by name as a plain array (used by dropdowns).

### `GET /api/services/{id}`

Returns one service, `404` if missing.

### `POST /api/services` — ADMIN

Request body (validation rules in brackets):

```json
{
  "name": "orders-api",                         // required, max 100, unique (case-insensitive)
  "baseUrl": "https://orders.example.com",      // required, must start with http:// or https://
  "healthPath": "/health",                      // optional, default /health, must start with /
  "checkIntervalSeconds": 60,                   // optional, default 60, range 10..86400
  "slowThresholdMs": 1000,                      // optional, default 1000, range 50..60000
  "expectedStatus": 200,                        // optional, default 200, range 100..599
  "enabled": true                               // optional, default true
}
```

`201` with the created resource, `409` on duplicate name, `400` on validation errors.

### `PUT /api/services/{id}` — ADMIN

Same body. Omitted optional fields keep the current values (except `name`, `baseUrl`, which are required).

### `DELETE /api/services/{id}` — ADMIN

`204`. Deletes the service and its check results, metrics, error groups, logs, alerts and rules that target it.

### `POST /api/services/{id}/check` — ADMIN

Runs one health check now and returns the stored result:

```json
{
  "id": 512,
  "serviceId": 2,
  "serviceName": "orders-service",
  "status": "SLOW",
  "statusCode": 200,
  "responseTimeMs": 920,
  "errorMessage": "Response time 920 ms is above slow threshold 700 ms",
  "checkedAt": "2026-12-30T05:58:21Z"
}
```

### `GET /api/services/{id}/checks`

Query: `page`, `size`. Newest first. Returns a page of check results.

## Metrics

### `POST /api/metrics` — ADMIN

```json
{
  "serviceId": 1,          // required, existing service
  "endpoint": "/api/payments", // required, max 255
  "method": "GET",         // optional, default GET, max 10
  "statusCode": 200,       // required, 100..599
  "responseTimeMs": 143    // required, 0..600000
}
```

`201` with `{ id, serviceId, serviceName, endpoint, method, statusCode, responseTimeMs, recordedAt }`. After saving,
enabled `ERROR_RATE` rules for the service are evaluated and may create an alert.

### `GET /api/metrics/summary`

Query: `serviceId` (optional), `hours` (default 24, range 1..720).

```json
{
  "totalRequests": 108,
  "totalErrors": 0,
  "errorRate": 0.0,
  "averageMs": 321.2,
  "p50Ms": 283,
  "p95Ms": 598,
  "maxMs": 637,
  "windowHours": 24
}
```

### `GET /api/metrics/endpoint-stats`

Query: `serviceId`, `hours`. Returns an array sorted by p95 descending:

```json
[
  {
    "serviceId": 1, "serviceName": "payments-api", "endpoint": "/api/checkout",
    "requests": 12, "errors": 0, "averageMs": 469.5, "p50Ms": 499, "p95Ms": 637, "maxMs": 637
  }
]
```

### `GET /api/metrics/slow-endpoints`

Query: `serviceId`, `hours` (24), `thresholdMs` (300), `limit` (10, 1..50). Returns endpoints whose p95 **or** average
is at or above the threshold, slowest p95 first:

```json
{ "endpoints": [ { "endpoint": "/api/checkout", "p95Ms": 637, "...": "..." } ], "thresholdMs": 300 }
```

### `GET /api/metrics/timeseries`

Query: `serviceId`, `endpoint`, `hours` (24), `bucketMinutes` (default 30 when hours ≤ 12, else 60, range 1..1440).

```json
{
  "bucket": "60m",
  "points": [
    { "timestamp": "2026-12-30T05:00:00Z", "value": 321.2, "requests": 9, "errors": 0 }
  ]
}
```

Empty buckets are included with zero values.

### `GET /api/metrics/endpoints`

Query: `serviceId` (optional). Distinct endpoints seen in the last 30 days (720 h), sorted.

### `GET /api/metrics/recent`

Query: `limit` (20, 1..200). Latest recorded metric rows, newest first.

## Errors

### `POST /api/errors` — ADMIN

```json
{
  "serviceId": 1,
  "exceptionType": "java.lang.IllegalStateException",
  "message": "Order 1001 failed",
  "stackTrace": "java.lang.IllegalStateException: Order 1001 failed\n\tat ..."
}
```

Validation: `serviceId` required and must exist (404 otherwise), `exceptionType` required max 255, `message` required
max 1000, `stackTrace` optional max 8000 (stored truncated to `app.monitoring.max-stack-trace-chars`).

`201` with the error group after the report:

```json
{
  "id": 5, "serviceId": 1, "serviceName": "payments-api",
  "fingerprint": "5f1c0b7d2a9e4c31",
  "exceptionType": "java.lang.IllegalStateException",
  "message": "Order 1001 failed",
  "stackTraceSnippet": "java.lang.IllegalStateException: Order 1001 failed\n\tat ...",
  "occurrenceCount": 1,
  "firstSeen": "2026-12-30T06:00:00Z",
  "lastSeen": "2026-12-30T06:00:00Z"
}
```

The same service, exception type and message (ignoring numbers, long hex ids and whitespace) returns the same `id`
with `occurrenceCount` increased by one and `lastSeen` updated.

### `GET /api/errors`

Query: `serviceId`, `minOccurrences`, `from` (ISO instant, matches `lastSeen >= from`), `q` (message or exception
type), `page`, `size`, `sort` (`lastSeen`, `firstSeen`, `occurrenceCount`, `exceptionType`, `id`), `direction`.
Default: `lastSeen desc`.

### `GET /api/errors/{id}`

One error group, `404` if missing.

## Logs

### `POST /api/logs` — ADMIN

```json
{
  "serviceId": 1,
  "level": "ERROR",                 // TRACE | DEBUG | INFO | WARN | ERROR
  "loggerName": "c.example.PaymentService",  // optional, default "app", max 150
  "message": "Payment gateway timeout",      // required, max 2000
  "loggedAt": "2026-12-30T06:00:00Z"         // optional, default now
}
```

`201` with `{ id, serviceId, serviceName, level, loggerName, message, loggedAt }`.

### `GET /api/logs`

Query: `serviceId`, `level`, `from`, `to` (ISO instants, `from` must not be after `to`), `q` (message or logger name),
`page`, `size` (default 25), `sort` (`loggedAt`, `level`, `id`, `loggerName`), `direction`. Default `loggedAt desc`.

## Alerts and rules

Alert shape:

```json
{
  "id": 5, "ruleId": 3, "ruleName": "Service down check", "ruleType": "SERVICE_DOWN",
  "serviceId": 3, "serviceName": "notifications-worker",
  "message": "notifications-worker is DOWN (HTTP 503)",
  "metricValue": 503.0, "severity": "CRITICAL", "status": "OPEN",
  "triggeredAt": "2026-12-30T06:01:02Z", "acknowledgedAt": null, "acknowledgedBy": null
}
```

### `GET /api/alerts`

Query: `status` (`OPEN` or `ACKNOWLEDGED`, omit for all), `serviceId`, `page`, `size`, `sort`
(`triggeredAt`, `status`, `severity`, `id`), `direction`. Default `triggeredAt desc`.

### `GET /api/alerts/recent`

Ten latest alerts as an array.

### `POST /api/alerts/{id}/acknowledge` — ADMIN

Sets `status: "ACKNOWLEDGED"`, `acknowledgedAt` and `acknowledgedBy` (JWT subject). `404` if the alert does not exist;
`409` if it is already acknowledged.

### `GET /api/alert-rules`

Array of rules:

```json
{
  "id": 1, "name": "Payments latency above 500 ms", "serviceId": 1, "serviceName": "payments-api",
  "ruleType": "LATENCY", "thresholdValue": 500.0, "windowMinutes": 10,
  "severity": "WARNING", "enabled": true, "createdAt": "2026-12-30T05:58:00Z"
}
```

### `POST /api/alert-rules` — ADMIN, `PUT /api/alert-rules/{id}` — ADMIN

```json
{
  "name": "Error rate above 5 percent",   // required, unique, max 120
  "serviceId": null,                       // optional; null = all applications
  "ruleType": "ERROR_RATE",               // LATENCY | ERROR_RATE | SERVICE_DOWN
  "thresholdValue": 5,                     // required, >= 0; ms for LATENCY, percent for ERROR_RATE
  "windowMinutes": 15,                     // optional, default 5, 1..1440
  "severity": "CRITICAL",                  // INFO | WARNING | CRITICAL, default WARNING
  "enabled": true                          // optional, default true
}
```

`201` on create. `400` on validation failure, `404` for an unknown service, `409` for a duplicate name.

### `DELETE /api/alert-rules/{id}` — ADMIN

`204`. Deletes the rule and the alerts it created.

## Analytics

### `GET /api/analytics/summary`

Query: `hours` (default 24, 1..720).

```json
{
  "totalServices": 3, "enabledServices": 3,
  "servicesUp": 1, "servicesDown": 1, "servicesSlow": 1,
  "windowHours": 24,
  "requests": 108, "failedRequests": 0, "errorRatePercent": 0.0,
  "averageResponseTimeMs": 321.2, "p95ResponseTimeMs": 598,
  "uptimePercent": 92.0,
  "errorEvents": 4, "errorOccurrences": 231,
  "openAlerts": 2, "acknowledgedAlerts": 1
}
```

`uptimePercent` is `null` when no health checks exist in the window. `servicesUp/Down/Slow` are based on each
application's last known status.

### `GET /api/analytics/uptime`

Query: `days` (default 7, 1..90).

```json
{
  "days": 7,
  "services": [
    {
      "serviceId": 1, "serviceName": "payments-api", "uptimePercent": 95.91,
      "days": [
        { "day": "2026-12-24", "totalChecks": 24, "upChecks": 21, "slowChecks": 2, "downChecks": 1, "uptimePercent": 95.83 }
      ]
    }
  ]
}
```

Days are UTC dates from `today - days + 1` to today. Days without checks have `totalChecks: 0` and
`uptimePercent: 0.0`. Uptime counts UP and SLOW checks as available.

### `GET /api/analytics/requests`

Query: `hours` (default 24, 1..720).

```json
{
  "hours": 24,
  "points": [
    { "bucket": "2026-12-30T05:00:00Z", "requests": 9, "errors": 0, "averageMs": 321.2 }
  ]
}
```

One point per hour, including empty hours.

## Demo targets (public)

| Method | Path | Result |
|---|---|---|
| GET | `/api/demo/ok` | `200 {"status":"ok"}` |
| GET | `/api/demo/slow?delayMs=900` | Sleeps `delayMs` (clamped 0..10000) then `200` |
| GET | `/api/demo/fail` | `503 {"status":"unavailable"}` |

Register them as applications with base URL `http://localhost:8080` to see UP, SLOW and DOWN checks and alert firing
locally.

## Example session with curl

```bash
TOKEN=$(curl -s -X POST http://localhost:8080/api/auth/login \
  -H 'Content-Type: application/json' \
  -d '{"username":"admin","password":"admin123"}' | sed -E 's/.*"token":"([^"]+)".*/\1/')

# Register an application
curl -s -X POST http://localhost:8080/api/services \
  -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  -d '{"name":"checkout-api","baseUrl":"http://localhost:8080","healthPath":"/api/demo/slow?delayMs=800","slowThresholdMs":200}'

# Run a health check on it (use the returned id)
curl -s -X POST http://localhost:8080/api/services/4/check -H "Authorization: Bearer $TOKEN"

# Dashboard cards
curl -s "http://localhost:8080/api/analytics/summary?hours=24" -H "Authorization: Bearer $TOKEN"
```
