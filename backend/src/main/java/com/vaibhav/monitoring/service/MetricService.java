package com.vaibhav.monitoring.service;

import com.vaibhav.monitoring.dto.MetricDtos;
import com.vaibhav.monitoring.entity.ApiMetric;
import com.vaibhav.monitoring.entity.MonitoredService;
import com.vaibhav.monitoring.mapper.DtoMapper;
import com.vaibhav.monitoring.repository.ApiMetricRepository;
import com.vaibhav.monitoring.util.LatencyCalculator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.*;

@Service
public class MetricService {

    private static final Logger log = LoggerFactory.getLogger(MetricService.class);
    public static final int MAX_WINDOW_HOURS = 720;

    private final ApiMetricRepository metricRepository;
    private final MonitoredServiceManager serviceManager;
    private final AlertService alertService;

    public MetricService(ApiMetricRepository metricRepository, MonitoredServiceManager serviceManager, AlertService alertService) {
        this.metricRepository = metricRepository;
        this.serviceManager = serviceManager;
        this.alertService = alertService;
    }

    @Transactional
    public MetricDtos.MetricResponse record(MetricDtos.MetricRequest request) {
        MonitoredService service = serviceManager.getEntity(request.serviceId());
        ApiMetric metric = ApiMetric.builder()
                .service(service)
                .endpoint(request.endpoint().trim())
                .method(request.method() == null || request.method().isBlank() ? "GET" : request.method().trim().toUpperCase())
                .statusCode(request.statusCode())
                .responseTimeMs(request.responseTimeMs())
                .recordedAt(Instant.now())
                .build();
        ApiMetric saved = metricRepository.save(metric);
        alertService.evaluateAfterMetric(service);
        log.debug("Recorded metric service='{}' endpoint='{}' status={} time={}ms", service.getName(),
                saved.getEndpoint(), saved.getStatusCode(), saved.getResponseTimeMs());
        return DtoMapper.toMetricResponse(saved);
    }

    @Transactional(readOnly = true)
    public MetricDtos.MetricsSummary summary(Long serviceId, int hours) {
        int window = validateHours(hours);
        List<MetricDtos.MetricSample> samples = samples(serviceId, window);
        return summarize(samples, window);
    }

    @Transactional(readOnly = true)
    public List<MetricDtos.EndpointStats> endpointStats(Long serviceId, int hours) {
        int window = validateHours(hours);
        return aggregateByEndpoint(samples(serviceId, window));
    }

    @Transactional(readOnly = true)
    public MetricDtos.SlowEndpointResponse slowEndpoints(Long serviceId, int hours, int thresholdMs, int limit) {
        int window = validateHours(hours);
        int safeLimit = Math.min(Math.max(limit, 1), 50);
        List<MetricDtos.EndpointStats> slow = aggregateByEndpoint(samples(serviceId, window)).stream()
                .filter(s -> s.p95Ms() >= thresholdMs || s.averageMs() >= thresholdMs)
                .sorted(Comparator.comparingLong(MetricDtos.EndpointStats::p95Ms).reversed()
                        .thenComparing(Comparator.comparingDouble(MetricDtos.EndpointStats::averageMs).reversed()))
                .limit(safeLimit)
                .toList();
        return new MetricDtos.SlowEndpointResponse(slow, thresholdMs);
    }

    @Transactional(readOnly = true)
    public MetricDtos.LatencyTimeSeries latencyTimeSeries(Long serviceId, String endpoint, int hours, Integer bucketMinutes) {
        int window = validateHours(hours);
        int bucket = bucketMinutes == null ? (window <= 12 ? 30 : 60) : Math.min(Math.max(bucketMinutes, 1), 1440);
        Instant now = Instant.now();
        Instant from = now.minus(Duration.ofHours(window));
        List<MetricDtos.MetricSample> samples = samples(serviceId, window).stream()
                .filter(s -> endpoint == null || endpoint.isBlank() || s.endpoint().equalsIgnoreCase(endpoint))
                .toList();

        long bucketMillis = bucket * 60_000L;
        long firstBucket = Math.floorDiv(from.toEpochMilli(), bucketMillis) * bucketMillis;
        long lastBucket = Math.floorDiv(now.toEpochMilli(), bucketMillis) * bucketMillis;
        Map<Long, List<MetricDtos.MetricSample>> grouped = new TreeMap<>();
        for (MetricDtos.MetricSample sample : samples) {
            long key = Math.floorDiv(sample.recordedAt().toEpochMilli(), bucketMillis) * bucketMillis;
            grouped.computeIfAbsent(key, k -> new ArrayList<>()).add(sample);
        }
        List<MetricDtos.TimeSeriesPoint> points = new ArrayList<>();
        for (long bucketStart = firstBucket; bucketStart <= lastBucket; bucketStart += bucketMillis) {
            List<MetricDtos.MetricSample> inBucket = grouped.getOrDefault(bucketStart, List.of());
            long errors = inBucket.stream().filter(s -> s.statusCode() >= 500).count();
            List<Integer> latencies = inBucket.stream().map(MetricDtos.MetricSample::responseTimeMs).toList();
            points.add(new MetricDtos.TimeSeriesPoint(Instant.ofEpochMilli(bucketStart),
                    LatencyCalculator.average(latencies), inBucket.size(), errors));
        }
        return new MetricDtos.LatencyTimeSeries(bucket + "m", points);
    }

    @Transactional(readOnly = true)
    public List<String> endpoints(Long serviceId) {
        // Distinct endpoints are derived from the last 30 days of metrics.
        return samples(serviceId, MAX_WINDOW_HOURS).stream()
                .map(MetricDtos.MetricSample::endpoint)
                .distinct()
                .sorted()
                .toList();
    }

    @Transactional(readOnly = true)
    public List<MetricDtos.MetricResponse> recent(int limit) {
        int safeLimit = Math.min(Math.max(limit, 1), 200);
        return metricRepository.findTop200ByOrderByRecordedAtDesc().stream()
                .limit(safeLimit)
                .map(DtoMapper::toMetricResponse)
                .toList();
    }

    public MetricDtos.MetricsSummary summarize(List<MetricDtos.MetricSample> samples, int windowHours) {
        List<Integer> latencies = samples.stream().map(MetricDtos.MetricSample::responseTimeMs).toList();
        long errors = samples.stream().filter(s -> s.statusCode() >= 500).count();
        long total = samples.size();
        double errorRate = total == 0 ? 0.0 : LatencyCalculator.round2(errors * 100.0 / total);
        return new MetricDtos.MetricsSummary(total, errors, errorRate,
                LatencyCalculator.average(latencies),
                LatencyCalculator.percentile(latencies, 50),
                LatencyCalculator.percentile(latencies, 95),
                LatencyCalculator.max(latencies),
                windowHours);
    }

    public List<MetricDtos.EndpointStats> aggregateByEndpoint(List<MetricDtos.MetricSample> samples) {
        Map<String, List<MetricDtos.MetricSample>> byEndpoint = new LinkedHashMap<>();
        for (MetricDtos.MetricSample sample : samples) {
            byEndpoint.computeIfAbsent(sample.serviceId() + "|" + sample.endpoint(), k -> new ArrayList<>()).add(sample);
        }
        List<MetricDtos.EndpointStats> stats = new ArrayList<>();
        for (List<MetricDtos.MetricSample> group : byEndpoint.values()) {
            MetricDtos.MetricSample first = group.get(0);
            List<Integer> latencies = group.stream().map(MetricDtos.MetricSample::responseTimeMs).toList();
            long errors = group.stream().filter(s -> s.statusCode() >= 500).count();
            stats.add(new MetricDtos.EndpointStats(first.serviceId(), first.serviceName(), first.endpoint(),
                    group.size(), errors, LatencyCalculator.average(latencies),
                    LatencyCalculator.percentile(latencies, 50),
                    LatencyCalculator.percentile(latencies, 95),
                    LatencyCalculator.max(latencies)));
        }
        stats.sort(Comparator.comparingLong(MetricDtos.EndpointStats::p95Ms).reversed());
        return stats;
    }

    private List<MetricDtos.MetricSample> samples(Long serviceId, int hours) {
        Instant from = Instant.now().minus(Duration.ofHours(hours));
        return metricRepository.findInWindow(from, serviceId).stream()
                .map(m -> new MetricDtos.MetricSample(m.getService().getId(), m.getService().getName(), m.getEndpoint(),
                        m.getStatusCode(), m.getResponseTimeMs(), m.getRecordedAt()))
                .toList();
    }

    private int validateHours(int hours) {
        if (hours < 1 || hours > MAX_WINDOW_HOURS) {
            throw new com.vaibhav.monitoring.exception.ApiException(org.springframework.http.HttpStatus.BAD_REQUEST,
                    "hours must be between 1 and " + MAX_WINDOW_HOURS);
        }
        return hours;
    }
}
