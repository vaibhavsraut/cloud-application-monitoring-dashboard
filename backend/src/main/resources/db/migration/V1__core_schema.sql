-- Core schema for the application monitoring platform.
-- All tables use InnoDB, foreign keys and indexes for the query patterns used by the API.

CREATE TABLE app_users (
    id            BIGINT AUTO_INCREMENT PRIMARY KEY,
    username      VARCHAR(60)  NOT NULL,
    password_hash VARCHAR(100) NOT NULL,
    role          VARCHAR(20)  NOT NULL DEFAULT 'ADMIN',
    created_at    TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_app_users_username UNIQUE (username)
) ENGINE = InnoDB;

CREATE TABLE monitored_services (
    id                     BIGINT AUTO_INCREMENT PRIMARY KEY,
    name                   VARCHAR(100) NOT NULL,
    base_url               VARCHAR(500) NOT NULL,
    health_path            VARCHAR(255) NOT NULL DEFAULT '/actuator/health',
    check_interval_seconds INT          NOT NULL DEFAULT 60,
    slow_threshold_ms      INT          NOT NULL DEFAULT 1000,
    expected_status        INT          NOT NULL DEFAULT 200,
    enabled                BOOLEAN      NOT NULL DEFAULT TRUE,
    last_status            VARCHAR(10)  NULL,
    last_checked_at        TIMESTAMP    NULL,
    last_response_time_ms  INT          NULL,
    created_at             TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at             TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT uk_monitored_services_name UNIQUE (name)
) ENGINE = InnoDB;

CREATE TABLE check_results (
    id               BIGINT AUTO_INCREMENT PRIMARY KEY,
    service_id       BIGINT       NOT NULL,
    status           VARCHAR(10)  NOT NULL,
    status_code      INT          NULL,
    response_time_ms INT          NOT NULL,
    error_message    VARCHAR(500) NULL,
    checked_at       TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_check_results_service FOREIGN KEY (service_id) REFERENCES monitored_services (id) ON DELETE CASCADE,
    INDEX idx_check_results_service_time (service_id, checked_at),
    INDEX idx_check_results_time (checked_at)
) ENGINE = InnoDB;

CREATE TABLE api_metrics (
    id               BIGINT AUTO_INCREMENT PRIMARY KEY,
    service_id       BIGINT       NOT NULL,
    endpoint         VARCHAR(255) NOT NULL,
    method           VARCHAR(10)  NOT NULL DEFAULT 'GET',
    status_code      INT          NOT NULL,
    response_time_ms INT          NOT NULL,
    recorded_at      TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_api_metrics_service FOREIGN KEY (service_id) REFERENCES monitored_services (id) ON DELETE CASCADE,
    INDEX idx_api_metrics_service_time (service_id, recorded_at),
    INDEX idx_api_metrics_endpoint (service_id, endpoint, recorded_at),
    INDEX idx_api_metrics_recorded_at (recorded_at)
) ENGINE = InnoDB;

CREATE TABLE error_events (
    id                    BIGINT AUTO_INCREMENT PRIMARY KEY,
    service_id            BIGINT        NOT NULL,
    fingerprint           VARCHAR(64)   NOT NULL,
    exception_type        VARCHAR(255)  NOT NULL,
    message               VARCHAR(1000) NOT NULL,
    stack_trace_snippet   TEXT          NULL,
    occurrence_count      INT           NOT NULL DEFAULT 1,
    first_seen            TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    last_seen             TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_error_events_service FOREIGN KEY (service_id) REFERENCES monitored_services (id) ON DELETE CASCADE,
    CONSTRAINT uk_error_events_fingerprint UNIQUE (service_id, fingerprint),
    INDEX idx_error_events_service_seen (service_id, last_seen),
    INDEX idx_error_events_seen (last_seen)
) ENGINE = InnoDB;

CREATE TABLE service_logs (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    service_id  BIGINT       NOT NULL,
    level       VARCHAR(10)  NOT NULL,
    logger_name VARCHAR(150) NOT NULL DEFAULT 'app',
    message     VARCHAR(2000) NOT NULL,
    logged_at   TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_service_logs_service FOREIGN KEY (service_id) REFERENCES monitored_services (id) ON DELETE CASCADE,
    INDEX idx_service_logs_service_time (service_id, logged_at),
    INDEX idx_service_logs_level_time (level, logged_at),
    INDEX idx_service_logs_logged_at (logged_at),
    FULLTEXT INDEX ft_service_logs_message (message)
) ENGINE = InnoDB;

CREATE TABLE alert_rules (
    id              BIGINT AUTO_INCREMENT PRIMARY KEY,
    name            VARCHAR(120)  NOT NULL,
    service_id      BIGINT        NULL,
    rule_type       VARCHAR(20)   NOT NULL,
    threshold_value DOUBLE        NOT NULL,
    window_minutes  INT           NOT NULL DEFAULT 5,
    severity        VARCHAR(10)   NOT NULL DEFAULT 'WARNING',
    enabled         BOOLEAN       NOT NULL DEFAULT TRUE,
    created_at      TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_alert_rules_service FOREIGN KEY (service_id) REFERENCES monitored_services (id) ON DELETE CASCADE,
    CONSTRAINT uk_alert_rules_name UNIQUE (name),
    INDEX idx_alert_rules_type (rule_type, enabled)
) ENGINE = InnoDB;

CREATE TABLE alerts (
    id              BIGINT AUTO_INCREMENT PRIMARY KEY,
    rule_id         BIGINT       NOT NULL,
    service_id      BIGINT       NULL,
    message         VARCHAR(500) NOT NULL,
    metric_value    DOUBLE       NOT NULL,
    severity        VARCHAR(10)  NOT NULL,
    status          VARCHAR(15)  NOT NULL DEFAULT 'OPEN',
    triggered_at    TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    acknowledged_at TIMESTAMP    NULL,
    acknowledged_by VARCHAR(60)  NULL,
    CONSTRAINT fk_alerts_rule FOREIGN KEY (rule_id) REFERENCES alert_rules (id) ON DELETE CASCADE,
    CONSTRAINT fk_alerts_service FOREIGN KEY (service_id) REFERENCES monitored_services (id) ON DELETE CASCADE,
    INDEX idx_alerts_status_time (status, triggered_at),
    INDEX idx_alerts_rule_service (rule_id, service_id, triggered_at)
) ENGINE = InnoDB;
