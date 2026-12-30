-- DEMO / SEED DATA ONLY. These rows are generated for a local demo of the dashboard.
-- The three seeded services point at the built-in /api/demo/* endpoints of this backend, so the
-- scheduler performs real checks against them (payments-api=UP, orders-service=SLOW, notifications-worker=DOWN).
-- They are not real production metrics, real client data or real deployments.

-- Demo login accounts: admin / admin123 (full access) and viewer / viewer123 (read only).
INSERT INTO app_users (username, password_hash, role)
VALUES ('admin', '$2a$10$6g4H4DauADF20i0Q6I39K.WqNPfZ.luYSzK7CrK3DQcFzDnPBWEt6', 'ADMIN'),
       ('viewer', '$2a$10$YztjG3aJM0RP2VFpKSv89.0//h.t24Chq8pwjPr8MPFKHZFMd5loa', 'VIEWER');

INSERT INTO monitored_services
    (name, base_url, health_path, check_interval_seconds, slow_threshold_ms, expected_status, enabled, last_status, last_checked_at, last_response_time_ms)
VALUES
    ('payments-api', 'http://localhost:8080', '/api/demo/ok', 60, 800, 200, TRUE, 'UP', DATE_SUB(NOW(), INTERVAL 1 MINUTE), 143),
    ('orders-service', 'http://localhost:8080', '/api/demo/slow?delayMs=900', 90, 700, 200, TRUE, 'SLOW', DATE_SUB(NOW(), INTERVAL 2 MINUTE), 1210),
    ('notifications-worker', 'http://localhost:8080', '/api/demo/fail', 120, 600, 200, TRUE, 'DOWN', DATE_SUB(NOW(), INTERVAL 3 MINUTE), 3000);

-- Hourly health checks for the last 7 days (3 services x 168 hours).
INSERT INTO check_results (service_id, status, status_code, response_time_ms, checked_at, error_message)
WITH RECURSIVE hours AS (
    SELECT 0 AS n
    UNION ALL
    SELECT n + 1 FROM hours WHERE n < 167
)
SELECT s.id,
       CASE
           WHEN s.name = 'notifications-worker' AND MOD(h.n, 19) = 0 THEN 'DOWN'
           WHEN MOD(h.n + s.id, 23) = 0 THEN 'DOWN'
           WHEN MOD(h.n + s.id, 9) = 0 THEN 'SLOW'
           ELSE 'UP'
       END,
       CASE
           WHEN s.name = 'notifications-worker' AND MOD(h.n, 19) = 0 THEN 503
           WHEN MOD(h.n + s.id, 23) = 0 THEN 502
           ELSE 200
       END,
       CASE
           WHEN s.name = 'notifications-worker' AND MOD(h.n, 19) = 0 THEN 3000
           WHEN MOD(h.n + s.id, 23) = 0 THEN 2500
           WHEN MOD(h.n + s.id, 9) = 0 THEN 1050 + MOD(h.n, 400)
           ELSE 110 + MOD(h.n * 7 + s.id * 13, 180)
       END,
       DATE_SUB(NOW(), INTERVAL h.n HOUR),
       CASE
           WHEN s.name = 'notifications-worker' AND MOD(h.n, 19) = 0 THEN 'Connection timed out after 3000 ms'
           WHEN MOD(h.n + s.id, 23) = 0 THEN 'Remote service returned HTTP 502'
           ELSE NULL
       END
FROM monitored_services s
CROSS JOIN hours h;

-- Request metrics for 3 demo endpoints per service, over the last 5 days, every 2 hours.
INSERT INTO api_metrics (service_id, endpoint, method, status_code, response_time_ms, recorded_at)
WITH RECURSIVE slots AS (
    SELECT 0 AS n
    UNION ALL
    SELECT n + 1 FROM slots WHERE n < 59
)
SELECT s.id,
       e.endpoint,
       e.method,
       CASE WHEN MOD(sl.n + s.id, 17) = 0 THEN 500 ELSE 200 END,
       e.base_ms + MOD(sl.n * 23 + s.id * 31 + LENGTH(e.endpoint) * 11, e.jitter_ms),
       DATE_SUB(NOW(), INTERVAL sl.n * 2 HOUR)
FROM monitored_services s
CROSS JOIN (
    SELECT '/api/checkout' AS endpoint, 'POST' AS method, 240 AS base_ms, 400 AS jitter_ms
    UNION ALL SELECT '/api/orders', 'GET', 90, 220
    UNION ALL SELECT '/api/payments', 'GET', 140, 300
) e
CROSS JOIN slots sl;

INSERT INTO error_events
    (service_id, fingerprint, exception_type, message, stack_trace_snippet, occurrence_count, first_seen, last_seen)
VALUES
    (1, 'a1f3c9d4e5b60718', 'java.sql.SQLTransientConnectionException',
     'HikariPool-1 - Connection is not available, request timed out after 3000ms',
     'java.sql.SQLTransientConnectionException: HikariPool-1 - Connection is not available\n\tat com.zaxxer.hikari.pool.HikariPool.createTimeoutException(HikariPool.java:696)\n\tat com.zaxxer.hikari.pool.HikariPool.getConnection(HikariPool.java:197)\n\tat com.vaibhav.payments.PaymentRepository.save(PaymentRepository.java:44)',
     37, DATE_SUB(NOW(), INTERVAL 6 DAY), DATE_SUB(NOW(), INTERVAL 40 MINUTE)),
    (1, 'b7d2e1f0a9c83456', 'java.lang.NullPointerException',
     'Cannot invoke "String.length()" because "payload.id" is null',
     'java.lang.NullPointerException: Cannot invoke "String.length()" because "payload.id" is null\n\tat com.vaibhav.payments.PaymentMapper.toEntity(PaymentMapper.java:28)',
     12, DATE_SUB(NOW(), INTERVAL 3 DAY), DATE_SUB(NOW(), INTERVAL 5 HOUR)),
    (2, 'c3e4f5a6b7c8d9e0', 'org.springframework.web.client.ResourceAccessException',
     'I/O error on GET request for "https://inventory.demo.internal/stock": Read timed out',
     'org.springframework.web.client.ResourceAccessException: I/O error on GET request\nCaused by: java.net.SocketTimeoutException: Read timed out',
     58, DATE_SUB(NOW(), INTERVAL 7 DAY), DATE_SUB(NOW(), INTERVAL 12 MINUTE)),
    (3, 'd9e8f7a6b5c4d3e2', 'java.net.ConnectException',
     'Connection refused: mail-gateway.demo.internal/10.0.4.19:2525',
     'java.net.ConnectException: Connection refused\n\tat java.base/sun.nio.ch.Net.pollConnect(Native Method)\n\tat com.vaibhav.notifications.MailClient.send(MailClient.java:71)',
     124, DATE_SUB(NOW(), INTERVAL 6 DAY), DATE_SUB(NOW(), INTERVAL 3 MINUTE));

-- 240 demo log lines spread over the last 3 days.
INSERT INTO service_logs (service_id, level, logger_name, message, logged_at)
WITH RECURSIVE log_rows AS (
    SELECT 0 AS n
    UNION ALL
    SELECT n + 1 FROM log_rows WHERE n < 239
)
SELECT 1 + MOD(l.n, 3),
       CASE
           WHEN MOD(l.n, 13) = 0 THEN 'ERROR'
           WHEN MOD(l.n, 7) = 0 THEN 'WARN'
           WHEN MOD(l.n, 11) = 0 THEN 'DEBUG'
           ELSE 'INFO'
       END,
       CASE MOD(l.n, 3)
           WHEN 0 THEN 'c.v.monitoring.demo.PaymentController'
           WHEN 1 THEN 'c.v.monitoring.demo.OrderService'
           ELSE 'c.v.monitoring.demo.NotificationWorker'
       END,
       CASE MOD(l.n, 6)
           WHEN 0 THEN 'Request completed in 142 ms with status 200'
           WHEN 1 THEN 'Health probe finished: status=UP latency=118ms'
           WHEN 2 THEN 'Retrying downstream call attempt=2 endpoint=/api/stock'
           WHEN 3 THEN 'Order state transition PENDING -> PAID orderId=DEMO-1042'
           WHEN 4 THEN 'Slow query detected: 1180 ms for select * from payments'
           ELSE 'Mail dispatch failed: connection refused'
       END,
       DATE_SUB(NOW(), INTERVAL l.n * 18 MINUTE)
FROM log_rows l;

INSERT INTO alert_rules (name, service_id, rule_type, threshold_value, window_minutes, severity, enabled)
VALUES
    ('Payments latency above 500 ms', 1, 'LATENCY', 500, 10, 'WARNING', TRUE),
    ('Error rate above 5 percent', NULL, 'ERROR_RATE', 5, 15, 'CRITICAL', TRUE),
    ('Service down check', NULL, 'SERVICE_DOWN', 1, 5, 'CRITICAL', TRUE),
    ('Orders slow response above 1000 ms', 2, 'LATENCY', 1000, 10, 'WARNING', FALSE);

INSERT INTO alerts
    (rule_id, service_id, message, metric_value, severity, status, triggered_at, acknowledged_at, acknowledged_by)
VALUES
    (3, 3, 'notifications-worker is DOWN (HTTP 503)', 503, 'CRITICAL', 'OPEN', DATE_SUB(NOW(), INTERVAL 3 MINUTE), NULL, NULL),
    (1, 1, 'Latency 640 ms above threshold 500 ms on payments-api', 640, 'WARNING', 'OPEN', DATE_SUB(NOW(), INTERVAL 55 MINUTE), NULL, NULL),
    (2, 2, 'Error rate 8.2 percent above threshold 5 percent on orders-service', 8.2, 'CRITICAL', 'ACKNOWLEDGED', DATE_SUB(NOW(), INTERVAL 1 DAY), DATE_SUB(NOW(), INTERVAL 20 HOUR), 'admin');
