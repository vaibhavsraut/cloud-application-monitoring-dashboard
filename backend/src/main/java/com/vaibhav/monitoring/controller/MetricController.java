package com.vaibhav.monitoring.controller;

import com.vaibhav.monitoring.dto.MetricDtos;
import com.vaibhav.monitoring.service.MetricService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/metrics")
@Tag(name = "API response-time metrics")
public class MetricController {

    private final MetricService metricService;

    public MetricController(MetricService metricService) {
        this.metricService = metricService;
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Record the latency and status code of one API request (ADMIN)")
    public MetricDtos.MetricResponse record(@Valid @RequestBody MetricDtos.MetricRequest request) {
        return metricService.record(request);
    }

    @GetMapping("/summary")
    @Operation(summary = "Request count, error rate, average, p50 and p95 latency for a time window")
    public MetricDtos.MetricsSummary summary(@RequestParam(required = false) Long serviceId,
                                             @RequestParam(defaultValue = "24") int hours) {
        return metricService.summary(serviceId, hours);
    }

    @GetMapping("/endpoint-stats")
    @Operation(summary = "Latency statistics per endpoint")
    public List<MetricDtos.EndpointStats> endpointStats(@RequestParam(required = false) Long serviceId,
                                                        @RequestParam(defaultValue = "24") int hours) {
        return metricService.endpointStats(serviceId, hours);
    }

    @GetMapping("/slow-endpoints")
    @Operation(summary = "Endpoints whose p95 or average latency reaches the threshold, slowest first")
    public MetricDtos.SlowEndpointResponse slowEndpoints(@RequestParam(required = false) Long serviceId,
                                                         @RequestParam(defaultValue = "24") int hours,
                                                         @RequestParam(defaultValue = "300") int thresholdMs,
                                                         @RequestParam(defaultValue = "10") int limit) {
        return metricService.slowEndpoints(serviceId, hours, thresholdMs, limit);
    }

    @GetMapping("/timeseries")
    @Operation(summary = "Average latency time series, bucketed by 30 or 60 minutes")
    public MetricDtos.LatencyTimeSeries timeseries(@RequestParam(required = false) Long serviceId,
                                                   @RequestParam(required = false) String endpoint,
                                                   @RequestParam(defaultValue = "24") int hours,
                                                   @RequestParam(required = false) Integer bucketMinutes) {
        return metricService.latencyTimeSeries(serviceId, endpoint, hours, bucketMinutes);
    }

    @GetMapping("/endpoints")
    @Operation(summary = "Distinct endpoint names seen in the last 30 days")
    public List<String> endpoints(@RequestParam(required = false) Long serviceId) {
        return metricService.endpoints(serviceId);
    }

    @GetMapping("/recent")
    @Operation(summary = "Most recent recorded requests")
    public List<MetricDtos.MetricResponse> recent(@RequestParam(defaultValue = "20") int limit) {
        return metricService.recent(limit);
    }
}
