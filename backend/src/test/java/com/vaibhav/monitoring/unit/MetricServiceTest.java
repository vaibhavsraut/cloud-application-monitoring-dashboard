package com.vaibhav.monitoring.unit;

import com.vaibhav.monitoring.dto.MetricDtos;
import com.vaibhav.monitoring.entity.ApiMetric;
import com.vaibhav.monitoring.entity.MonitoredService;
import com.vaibhav.monitoring.exception.ApiException;
import com.vaibhav.monitoring.repository.ApiMetricRepository;
import com.vaibhav.monitoring.service.AlertService;
import com.vaibhav.monitoring.service.MetricService;
import com.vaibhav.monitoring.service.MonitoredServiceManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class MetricServiceTest {

    @Mock
    private ApiMetricRepository metricRepository;
    @Mock
    private MonitoredServiceManager serviceManager;
    @Mock
    private AlertService alertService;

    private MetricService metricService;
    private MonitoredService payments;

    @BeforeEach
    void setUp() {
        metricService = new MetricService(metricRepository, serviceManager, alertService);
        payments = MonitoredService.builder().id(1L).name("payments-api").build();
    }

    private MetricDtos.MetricSample sample(String endpoint, int status, int ms) {
        return new MetricDtos.MetricSample(1L, "payments-api", endpoint, status, ms, Instant.now());
    }

    @Test
    void summaryComputesCountsPercentilesAndErrorRate() {
        List<MetricDtos.MetricSample> samples = new ArrayList<>();
        for (int i = 1; i <= 10; i++) {
            samples.add(sample("/api/payments", i <= 2 ? 500 : 200, i * 100));
        }
        MetricDtos.MetricsSummary summary = metricService.summarize(samples, 24);

        assertEquals(10, summary.totalRequests());
        assertEquals(2, summary.totalErrors());
        assertEquals(20.0, summary.errorRate());
        assertEquals(550.0, summary.averageMs());
        assertEquals(500, summary.p50Ms());
        assertEquals(1000, summary.p95Ms());
        assertEquals(1000, summary.maxMs());
        assertEquals(24, summary.windowHours());
    }

    @Test
    void summaryOfEmptyWindowIsZero() {
        MetricDtos.MetricsSummary summary = metricService.summarize(List.of(), 6);
        assertEquals(0, summary.totalRequests());
        assertEquals(0.0, summary.errorRate());
        assertEquals(0.0, summary.averageMs());
        assertEquals(0, summary.p95Ms());
    }

    @Test
    void aggregateByEndpointGroupsAndSortsByP95() {
        List<MetricDtos.MetricSample> samples = List.of(
                sample("/api/payments", 200, 100), sample("/api/payments", 500, 300),
                sample("/api/orders", 200, 40), sample("/api/orders", 200, 60),
                sample("/api/orders", 200, 80));

        List<MetricDtos.EndpointStats> stats = metricService.aggregateByEndpoint(samples);

        assertEquals(2, stats.size());
        assertEquals("/api/payments", stats.get(0).endpoint());
        assertEquals(2, stats.get(0).requests());
        assertEquals(1, stats.get(0).errors());
        assertEquals(200.0, stats.get(0).averageMs());
        assertEquals(300, stats.get(0).maxMs());
        assertEquals("/api/orders", stats.get(1).endpoint());
        assertEquals(60.0, stats.get(1).averageMs());
    }

    @Test
    void recordingMetricEvaluatesAlertRules() {
        when(serviceManager.getEntity(1L)).thenReturn(payments);
        when(metricRepository.save(any(ApiMetric.class))).thenAnswer(inv -> {
            ApiMetric m = inv.getArgument(0);
            m.setId(21L);
            return m;
        });

        MetricDtos.MetricResponse response = metricService.record(
                new MetricDtos.MetricRequest(1L, "/api/payments", "post", 500, 250));

        assertEquals(21L, response.id());
        assertEquals("POST", response.method());
        assertEquals("payments-api", response.serviceName());
        verify(alertService).evaluateAfterMetric(payments);
    }

    @Test
    void invalidWindowIsRejected() {
        assertThrows(ApiException.class, () -> metricService.summary(null, 0));
        assertThrows(ApiException.class, () -> metricService.summary(null, 9999));
    }

    @Test
    void timeseriesBucketsMetricsByHourAndFillsGaps() {
        when(metricRepository.findInWindow(any(Instant.class), isNull())).thenReturn(List.of());
        MetricDtos.LatencyTimeSeries series = metricService.latencyTimeSeries(null, null, 3, 60);
        assertEquals("60m", series.bucket());
        assertEquals(4, series.points().size());
        assertTrue(series.points().stream().allMatch(p -> p.requests() == 0 && p.value() == 0.0));
    }
}
