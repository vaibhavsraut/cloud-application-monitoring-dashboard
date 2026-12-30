package com.vaibhav.monitoring.dto;

import jakarta.validation.constraints.*;

import java.time.Instant;
import java.util.List;

public class MetricDtos {

    public record MetricRequest(
            @NotNull(message = "serviceId is required") Long serviceId,
            @NotBlank(message = "endpoint is required") @Size(max = 255) String endpoint,
            @Size(max = 10) String method,
            @NotNull(message = "statusCode is required") @Min(100) @Max(599) Integer statusCode,
            @NotNull(message = "responseTimeMs is required") @Min(0) @Max(600000) Integer responseTimeMs) {
    }

    public record MetricResponse(
            Long id,
            Long serviceId,
            String serviceName,
            String endpoint,
            String method,
            Integer statusCode,
            Integer responseTimeMs,
            Instant recordedAt) {
    }

    /** Aggregated latency for one endpoint. */
    public record EndpointStats(
            Long serviceId,
            String serviceName,
            String endpoint,
            long requests,
            long errors,
            double averageMs,
            long p50Ms,
            long p95Ms,
            long maxMs) {
    }

    /** Projection row used by the service layer to aggregate metrics in memory. */
    public record MetricSample(Long serviceId, String serviceName, String endpoint, int statusCode, int responseTimeMs, Instant recordedAt) {
    }

    public record SlowEndpointResponse(List<EndpointStats> endpoints, int thresholdMs) {
    }

    public record TimeSeriesPoint(Instant timestamp, double value, long requests, long errors) {
    }

    public record LatencyTimeSeries(String bucket, List<TimeSeriesPoint> points) {
    }

    public record MetricsSummary(
            long totalRequests,
            long totalErrors,
            double errorRate,
            double averageMs,
            long p50Ms,
            long p95Ms,
            long maxMs,
            int windowHours) {
    }
}
