package com.vaibhav.monitoring.unit;

import com.vaibhav.monitoring.dto.AlertDtos;
import com.vaibhav.monitoring.entity.*;
import com.vaibhav.monitoring.exception.ConflictException;
import com.vaibhav.monitoring.repository.AlertRepository;
import com.vaibhav.monitoring.repository.AlertRuleRepository;
import com.vaibhav.monitoring.repository.ApiMetricRepository;
import com.vaibhav.monitoring.repository.MonitoredServiceRepository;
import com.vaibhav.monitoring.service.AlertService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AlertServiceTest {

    @Mock
    private AlertRuleRepository ruleRepository;
    @Mock
    private AlertRepository alertRepository;
    @Mock
    private ApiMetricRepository metricRepository;
    @Mock
    private MonitoredServiceRepository serviceRepository;

    private AlertService service;
    private MonitoredService payments;

    @BeforeEach
    void setUp() {
        service = new AlertService(ruleRepository, alertRepository, metricRepository, serviceRepository);
        payments = MonitoredService.builder().id(1L).name("payments-api").build();
    }

    private AlertRule rule(long id, RuleType type, double threshold, MonitoredService target, boolean enabled) {
        return AlertRule.builder().id(id).name("rule-" + id).ruleType(type).thresholdValue(threshold)
                .windowMinutes(5).severity("WARNING").enabled(enabled).service(target).build();
    }

    @Test
    void serviceDownCreatesAlertWhenNoOpenAlertExists() {
        AlertRule down = rule(3L, RuleType.SERVICE_DOWN, 1, null, true);
        when(ruleRepository.findByEnabledTrue()).thenReturn(List.of(down));
        when(alertRepository.existsByRuleIdAndServiceIdAndStatusAndTriggeredAtAfter(eq(3L), eq(1L), eq(AlertStatus.OPEN), any()))
                .thenReturn(false);

        service.evaluateAfterHealthCheck(payments, HealthStatus.DOWN, 503, 3000);

        ArgumentCaptor<Alert> captor = ArgumentCaptor.forClass(Alert.class);
        verify(alertRepository).save(captor.capture());
        Alert alert = captor.getValue();
        assertEquals(AlertStatus.OPEN, alert.getStatus());
        assertEquals(503.0, alert.getMetricValue());
        assertTrue(alert.getMessage().contains("payments-api is DOWN (HTTP 503)"));
        assertEquals(down, alert.getRule());
    }

    @Test
    void duplicateOpenAlertIsNotCreated() {
        AlertRule down = rule(3L, RuleType.SERVICE_DOWN, 1, null, true);
        when(ruleRepository.findByEnabledTrue()).thenReturn(List.of(down));
        when(alertRepository.existsByRuleIdAndServiceIdAndStatusAndTriggeredAtAfter(eq(3L), eq(1L), eq(AlertStatus.OPEN), any()))
                .thenReturn(true);

        service.evaluateAfterHealthCheck(payments, HealthStatus.DOWN, 500, 2500);

        verify(alertRepository, never()).save(any());
    }

    @Test
    void latencyAboveThresholdCreatesAlertAndBelowDoesNot() {
        AlertRule latency = rule(1L, RuleType.LATENCY, 500, payments, true);
        when(ruleRepository.findByEnabledTrue()).thenReturn(List.of(latency));
        when(alertRepository.existsByRuleIdAndServiceIdAndStatusAndTriggeredAtAfter(eq(1L), eq(1L), eq(AlertStatus.OPEN), any()))
                .thenReturn(false);

        service.evaluateAfterHealthCheck(payments, HealthStatus.SLOW, 200, 640);
        service.evaluateAfterHealthCheck(payments, HealthStatus.UP, 200, 300);

        verify(alertRepository, times(1)).save(any(Alert.class));
    }

    @Test
    void ruleForAnotherServiceIsSkipped() {
        MonitoredService orders = MonitoredService.builder().id(2L).name("orders-service").build();
        AlertRule latency = rule(2L, RuleType.LATENCY, 100, orders, true);
        when(ruleRepository.findByEnabledTrue()).thenReturn(List.of(latency));

        service.evaluateAfterHealthCheck(payments, HealthStatus.SLOW, 200, 5000);

        verify(alertRepository, never()).save(any());
    }

    @Test
    void errorRateAboveThresholdCreatesAlert() {
        AlertRule errorRate = rule(4L, RuleType.ERROR_RATE, 5, null, true);
        when(ruleRepository.findByEnabledTrue()).thenReturn(List.of(errorRate));
        List<ApiMetric> metrics = List.of(
                ApiMetric.builder().statusCode(500).build(), ApiMetric.builder().statusCode(500).build(),
                ApiMetric.builder().statusCode(200).build(), ApiMetric.builder().statusCode(200).build());
        when(metricRepository.findInWindow(any(Instant.class), eq(1L))).thenReturn(metrics);
        when(alertRepository.existsByRuleIdAndServiceIdAndStatusAndTriggeredAtAfter(eq(4L), eq(1L), eq(AlertStatus.OPEN), any()))
                .thenReturn(false);

        service.evaluateAfterMetric(payments);

        ArgumentCaptor<Alert> captor = ArgumentCaptor.forClass(Alert.class);
        verify(alertRepository).save(captor.capture());
        assertEquals(50.0, captor.getValue().getMetricValue());
        assertTrue(captor.getValue().getMessage().contains("Error rate 50.0 percent"));
    }

    @Test
    void errorRateBelowThresholdDoesNotCreateAlert() {
        AlertRule errorRate = rule(4L, RuleType.ERROR_RATE, 60, null, true);
        when(ruleRepository.findByEnabledTrue()).thenReturn(List.of(errorRate));
        when(metricRepository.findInWindow(any(Instant.class), eq(1L))).thenReturn(List.of(
                ApiMetric.builder().statusCode(500).build(), ApiMetric.builder().statusCode(200).build()));

        service.evaluateAfterMetric(payments);

        verify(alertRepository, never()).save(any());
    }

    @Test
    void acknowledgeSetsStatusUserAndTime() {
        AlertRule r = rule(1L, RuleType.LATENCY, 500, payments, true);
        Alert alert = Alert.builder().id(9L).rule(r).service(payments).message("slow").metricValue(640.0)
                .severity("WARNING").status(AlertStatus.OPEN).triggeredAt(Instant.now()).build();
        when(alertRepository.findDetailedById(9L)).thenReturn(Optional.of(alert));
        when(alertRepository.save(any(Alert.class))).thenAnswer(inv -> inv.getArgument(0));

        AlertDtos.AlertResponse response = service.acknowledge(9L, "admin");

        assertEquals(AlertStatus.ACKNOWLEDGED, response.status());
        assertEquals("admin", response.acknowledgedBy());
        assertNotNull(response.acknowledgedAt());
    }

    @Test
    void acknowledgingTwiceThrowsConflict() {
        AlertRule r = rule(1L, RuleType.LATENCY, 500, payments, true);
        Alert alert = Alert.builder().id(9L).rule(r).service(payments).message("slow").metricValue(640.0)
                .severity("WARNING").status(AlertStatus.ACKNOWLEDGED).triggeredAt(Instant.now()).build();
        when(alertRepository.findDetailedById(9L)).thenReturn(Optional.of(alert));

        assertThrows(ConflictException.class, () -> service.acknowledge(9L, "admin"));
    }

    @Test
    void creatingRuleWithUnknownServiceFails() {
        when(serviceRepository.findById(99L)).thenReturn(Optional.empty());
        AlertDtos.AlertRuleRequest request = new AlertDtos.AlertRuleRequest("bad", 99L, RuleType.LATENCY, 100.0, 5, "WARNING", true);
        assertThrows(com.vaibhav.monitoring.exception.ResourceNotFoundException.class, () -> service.createRule(request));
    }
}
