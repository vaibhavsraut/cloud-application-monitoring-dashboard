package com.vaibhav.monitoring.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public class AnalyticsDtos {

    public record AnalyticsSummary(
            long totalServices,
            long enabledServices,
            long servicesUp,
            long servicesDown,
            long servicesSlow,
            int windowHours,
            long requests,
            long failedRequests,
            double errorRatePercent,
            double averageResponseTimeMs,
            long p95ResponseTimeMs,
            Double uptimePercent,
            long errorEvents,
            long errorOccurrences,
            long openAlerts,
            long acknowledgedAlerts) {
    }

    public record DailyUptimeRow(LocalDate day, long totalChecks, long upChecks, long slowChecks, long downChecks, double uptimePercent) {
    }

    public record ServiceUptime(Long serviceId, String serviceName, List<DailyUptimeRow> days, double uptimePercent) {
    }

    public record UptimeResponse(int days, List<ServiceUptime> services) {
    }

    public record RequestSeriesPoint(Instant bucket, long requests, long errors, double averageMs) {
    }

    public record RequestSeriesResponse(int hours, List<RequestSeriesPoint> points) {
    }
}
