package com.vaibhav.monitoring.service;

import com.vaibhav.monitoring.dto.AnalyticsDtos;
import com.vaibhav.monitoring.dto.MetricDtos;
import com.vaibhav.monitoring.entity.CheckResult;
import com.vaibhav.monitoring.entity.HealthStatus;
import com.vaibhav.monitoring.entity.MonitoredService;
import com.vaibhav.monitoring.repository.*;
import com.vaibhav.monitoring.util.LatencyCalculator;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Service
public class AnalyticsService {

    private static final int MAX_DAYS = 90;

    private final MonitoredServiceRepository serviceRepository;
    private final CheckResultRepository checkResultRepository;
    private final ApiMetricRepository metricRepository;
    private final ErrorEventRepository errorRepository;
    private final AlertRepository alertRepository;
    private final MetricService metricService;

    public AnalyticsService(MonitoredServiceRepository serviceRepository, CheckResultRepository checkResultRepository,
                            ApiMetricRepository metricRepository, ErrorEventRepository errorRepository,
                            AlertRepository alertRepository, MetricService metricService) {
        this.serviceRepository = serviceRepository;
        this.checkResultRepository = checkResultRepository;
        this.metricRepository = metricRepository;
        this.errorRepository = errorRepository;
        this.alertRepository = alertRepository;
        this.metricService = metricService;
    }

    @Transactional(readOnly = true)
    public AnalyticsDtos.AnalyticsSummary summary(int hours) {
        if (hours < 1 || hours > MetricService.MAX_WINDOW_HOURS) {
            throw new com.vaibhav.monitoring.exception.ApiException(org.springframework.http.HttpStatus.BAD_REQUEST,
                    "hours must be between 1 and " + MetricService.MAX_WINDOW_HOURS);
        }
        Instant from = Instant.now().minus(Duration.ofHours(hours));
        List<MetricDtos.MetricSample> samples = metricRepository.findInWindow(from, null).stream()
                .map(m -> new MetricDtos.MetricSample(m.getService().getId(), m.getService().getName(), m.getEndpoint(),
                        m.getStatusCode(), m.getResponseTimeMs(), m.getRecordedAt()))
                .toList();
        MetricDtos.MetricsSummary metrics = metricService.summarize(samples, hours);

        List<CheckResult> checks = checkResultRepository.findByCheckedAtAfter(from);
        long available = checks.stream().filter(c -> c.getStatus() != HealthStatus.DOWN).count();
        Double uptime = checks.isEmpty() ? null : LatencyCalculator.round2(available * 100.0 / checks.size());

        return new AnalyticsDtos.AnalyticsSummary(
                serviceRepository.count(),
                serviceRepository.countByEnabledTrue(),
                serviceRepository.countByLastStatus(HealthStatus.UP),
                serviceRepository.countByLastStatus(HealthStatus.DOWN),
                serviceRepository.countByLastStatus(HealthStatus.SLOW),
                hours,
                metrics.totalRequests(),
                metrics.totalErrors(),
                metrics.errorRate(),
                metrics.averageMs(),
                metrics.p95Ms(),
                uptime,
                errorRepository.countByLastSeenAfter(from),
                errorRepository.sumOccurrencesSince(from),
                alertRepository.countByStatus(com.vaibhav.monitoring.entity.AlertStatus.OPEN),
                alertRepository.countByStatus(com.vaibhav.monitoring.entity.AlertStatus.ACKNOWLEDGED));
    }

    @Transactional(readOnly = true)
    public AnalyticsDtos.UptimeResponse uptime(int days) {
        if (days < 1 || days > MAX_DAYS) {
            throw new com.vaibhav.monitoring.exception.ApiException(org.springframework.http.HttpStatus.BAD_REQUEST,
                    "days must be between 1 and " + MAX_DAYS);
        }
        ZoneOffset zone = ZoneOffset.UTC;
        LocalDate today = LocalDate.now(zone);
        LocalDate firstDay = today.minusDays(days - 1L);
        Instant from = firstDay.atStartOfDay(zone).toInstant();

        List<MonitoredService> services = serviceRepository.findAll(org.springframework.data.domain.Sort.by("name"));
        List<CheckResult> checks = checkResultRepository.findByCheckedAtAfter(from);

        Map<Long, Map<LocalDate, long[]>> counters = new HashMap<>();
        for (CheckResult check : checks) {
            LocalDate day = LocalDate.ofInstant(check.getCheckedAt(), zone);
            long[] row = counters.computeIfAbsent(check.getService().getId(), k -> new HashMap<>())
                    .computeIfAbsent(day, k -> new long[4]);
            row[0]++;
            switch (check.getStatus()) {
                case UP -> row[1]++;
                case SLOW -> row[2]++;
                case DOWN -> row[3]++;
            }
        }

        List<AnalyticsDtos.ServiceUptime> result = new ArrayList<>();
        for (MonitoredService service : services) {
            Map<LocalDate, long[]> byDay = counters.getOrDefault(service.getId(), Map.of());
            List<AnalyticsDtos.DailyUptimeRow> rows = new ArrayList<>();
            long totalChecks = 0;
            long totalAvailable = 0;
            for (LocalDate day = firstDay; !day.isAfter(today); day = day.plusDays(1)) {
                long[] row = byDay.getOrDefault(day, new long[4]);
                double pct = row[0] == 0 ? 0.0 : LatencyCalculator.round2((row[1] + row[2]) * 100.0 / row[0]);
                rows.add(new AnalyticsDtos.DailyUptimeRow(day, row[0], row[1], row[2], row[3], pct));
                totalChecks += row[0];
                totalAvailable += row[1] + row[2];
            }
            double overall = totalChecks == 0 ? 0.0 : LatencyCalculator.round2(totalAvailable * 100.0 / totalChecks);
            result.add(new AnalyticsDtos.ServiceUptime(service.getId(), service.getName(), rows, overall));
        }
        return new AnalyticsDtos.UptimeResponse(days, result);
    }

    @Transactional(readOnly = true)
    public AnalyticsDtos.RequestSeriesResponse requestSeries(int hours) {
        if (hours < 1 || hours > MetricService.MAX_WINDOW_HOURS) {
            throw new com.vaibhav.monitoring.exception.ApiException(org.springframework.http.HttpStatus.BAD_REQUEST,
                    "hours must be between 1 and " + MetricService.MAX_WINDOW_HOURS);
        }
        Instant now = Instant.now();
        Instant from = now.minus(Duration.ofHours(hours));
        long bucketMs = 3600_000L;
        long firstBucket = from.truncatedTo(ChronoUnit.HOURS).toEpochMilli();
        long lastBucket = now.truncatedTo(ChronoUnit.HOURS).toEpochMilli();

        Map<Long, List<Integer>> latencies = new TreeMap<>();
        Map<Long, long[]> counts = new TreeMap<>();
        for (long b = firstBucket; b <= lastBucket; b += bucketMs) {
            latencies.put(b, new ArrayList<>());
            counts.put(b, new long[2]);
        }
        for (com.vaibhav.monitoring.entity.ApiMetric metric : metricRepository.findInWindow(from, null)) {
            long key = metric.getRecordedAt().truncatedTo(ChronoUnit.HOURS).toEpochMilli();
            if (!latencies.containsKey(key)) {
                continue;
            }
            latencies.get(key).add(metric.getResponseTimeMs());
            counts.get(key)[0]++;
            if (metric.getStatusCode() >= 500) {
                counts.get(key)[1]++;
            }
        }
        List<AnalyticsDtos.RequestSeriesPoint> points = new ArrayList<>();
        for (Map.Entry<Long, List<Integer>> entry : latencies.entrySet()) {
            long[] c = counts.get(entry.getKey());
            points.add(new AnalyticsDtos.RequestSeriesPoint(Instant.ofEpochMilli(entry.getKey()), c[0], c[1],
                    LatencyCalculator.average(entry.getValue())));
        }
        return new AnalyticsDtos.RequestSeriesResponse(hours, points);
    }
}
