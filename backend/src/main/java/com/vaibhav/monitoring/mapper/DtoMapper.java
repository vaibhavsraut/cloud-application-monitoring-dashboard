package com.vaibhav.monitoring.mapper;

import com.vaibhav.monitoring.dto.*;
import com.vaibhav.monitoring.entity.*;

/** Maps JPA entities to API DTOs. Entities never leave the service layer. */
public final class DtoMapper {

    private DtoMapper() {
    }

    public static ServiceDtos.ServiceResponse toServiceResponse(MonitoredService s) {
        return new ServiceDtos.ServiceResponse(
                s.getId(), s.getName(), s.getBaseUrl(), s.getHealthPath(),
                s.getCheckIntervalSeconds(), s.getSlowThresholdMs(), s.getExpectedStatus(),
                s.isEnabled(), s.getLastStatus(), s.getLastCheckedAt(), s.getLastResponseTimeMs(),
                s.getCreatedAt(), s.getUpdatedAt());
    }

    public static ServiceDtos.CheckResultResponse toCheckResponse(CheckResult c) {
        return new ServiceDtos.CheckResultResponse(
                c.getId(), c.getService().getId(), c.getService().getName(), c.getStatus(),
                c.getStatusCode(), c.getResponseTimeMs(), c.getErrorMessage(), c.getCheckedAt());
    }

    public static MetricDtos.MetricResponse toMetricResponse(ApiMetric m) {
        return new MetricDtos.MetricResponse(
                m.getId(), m.getService().getId(), m.getService().getName(), m.getEndpoint(),
                m.getMethod(), m.getStatusCode(), m.getResponseTimeMs(), m.getRecordedAt());
    }

    public static ErrorDtos.ErrorEventResponse toErrorResponse(ErrorEvent e) {
        return new ErrorDtos.ErrorEventResponse(
                e.getId(), e.getService().getId(), e.getService().getName(), e.getFingerprint(),
                e.getExceptionType(), e.getMessage(), e.getStackTraceSnippet(),
                e.getOccurrenceCount(), e.getFirstSeen(), e.getLastSeen());
    }

    public static LogDtos.LogEntryResponse toLogResponse(ServiceLog l) {
        return new LogDtos.LogEntryResponse(
                l.getId(), l.getService().getId(), l.getService().getName(), l.getLevel(),
                l.getLoggerName(), l.getMessage(), l.getLoggedAt());
    }

    public static AlertDtos.AlertRuleResponse toRuleResponse(AlertRule r) {
        return new AlertDtos.AlertRuleResponse(
                r.getId(), r.getName(),
                r.getService() != null ? r.getService().getId() : null,
                r.getService() != null ? r.getService().getName() : null,
                r.getRuleType(), r.getThresholdValue(), r.getWindowMinutes(), r.getSeverity(),
                r.isEnabled(), r.getCreatedAt());
    }

    public static AlertDtos.AlertResponse toAlertResponse(Alert a) {
        return new AlertDtos.AlertResponse(
                a.getId(), a.getRule().getId(), a.getRule().getName(), a.getRule().getRuleType(),
                a.getService() != null ? a.getService().getId() : null,
                a.getService() != null ? a.getService().getName() : null,
                a.getMessage(), a.getMetricValue(), a.getSeverity(), a.getStatus(),
                a.getTriggeredAt(), a.getAcknowledgedAt(), a.getAcknowledgedBy());
    }
}
