package com.vaibhav.monitoring.service;

import com.vaibhav.monitoring.dto.AlertDtos;
import com.vaibhav.monitoring.dto.PageResponse;
import com.vaibhav.monitoring.entity.*;
import com.vaibhav.monitoring.exception.ConflictException;
import com.vaibhav.monitoring.exception.ResourceNotFoundException;
import com.vaibhav.monitoring.mapper.DtoMapper;
import com.vaibhav.monitoring.repository.AlertRepository;
import com.vaibhav.monitoring.repository.AlertRuleRepository;
import com.vaibhav.monitoring.repository.ApiMetricRepository;
import com.vaibhav.monitoring.repository.MonitoredServiceRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

@Service
public class AlertService {

    private static final Logger log = LoggerFactory.getLogger(AlertService.class);

    private final AlertRuleRepository ruleRepository;
    private final AlertRepository alertRepository;
    private final ApiMetricRepository metricRepository;
    private final MonitoredServiceRepository serviceRepository;

    public AlertService(AlertRuleRepository ruleRepository, AlertRepository alertRepository,
                        ApiMetricRepository metricRepository, MonitoredServiceRepository serviceRepository) {
        this.ruleRepository = ruleRepository;
        this.alertRepository = alertRepository;
        this.metricRepository = metricRepository;
        this.serviceRepository = serviceRepository;
    }

    // ---------- Rules ----------

    @Transactional(readOnly = true)
    public List<AlertDtos.AlertRuleResponse> listRules() {
        return ruleRepository.findAllByOrderByIdAsc().stream().map(DtoMapper::toRuleResponse).toList();
    }

    @Transactional
    public AlertDtos.AlertRuleResponse createRule(AlertDtos.AlertRuleRequest request) {
        String name = request.name().trim();
        if (ruleRepository.existsByNameIgnoreCase(name)) {
            throw new ConflictException("An alert rule named '" + name + "' already exists");
        }
        AlertRule rule = AlertRule.builder()
                .name(name)
                .service(resolveService(request.serviceId()))
                .ruleType(request.ruleType())
                .thresholdValue(request.thresholdValue())
                .windowMinutes(request.windowMinutes() == null ? 5 : request.windowMinutes())
                .severity(request.severity() == null ? "WARNING" : request.severity())
                .enabled(request.enabled() == null || request.enabled())
                .build();
        AlertRule saved = ruleRepository.save(rule);
        log.info("Created alert rule '{}' (id={}, type={}, threshold={})", saved.getName(), saved.getId(), saved.getRuleType(), saved.getThresholdValue());
        return DtoMapper.toRuleResponse(saved);
    }

    @Transactional
    public AlertDtos.AlertRuleResponse updateRule(Long id, AlertDtos.AlertRuleRequest request) {
        AlertRule rule = ruleRepository.findWithServiceById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Alert rule " + id + " was not found"));
        String name = request.name().trim();
        ruleRepository.findAll().stream()
                .filter(other -> other.getName().equalsIgnoreCase(name) && !other.getId().equals(id))
                .findFirst()
                .ifPresent(other -> {
                    throw new ConflictException("An alert rule named '" + name + "' already exists");
                });
        rule.setName(name);
        rule.setService(resolveService(request.serviceId()));
        rule.setRuleType(request.ruleType());
        rule.setThresholdValue(request.thresholdValue());
        rule.setWindowMinutes(request.windowMinutes() == null ? rule.getWindowMinutes() : request.windowMinutes());
        rule.setSeverity(request.severity() == null ? rule.getSeverity() : request.severity());
        if (request.enabled() != null) {
            rule.setEnabled(request.enabled());
        }
        return DtoMapper.toRuleResponse(ruleRepository.save(rule));
    }

    @Transactional
    public void deleteRule(Long id) {
        AlertRule rule = ruleRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Alert rule " + id + " was not found"));
        alertRepository.deleteByRuleId(id);
        ruleRepository.delete(rule);
        log.info("Deleted alert rule '{}' (id={})", rule.getName(), id);
    }

    // ---------- Alerts ----------

    @Transactional(readOnly = true)
    public PageResponse<AlertDtos.AlertResponse> listAlerts(AlertStatus status, Long serviceId, Pageable pageable) {
        Page<Alert> page = alertRepository.search(status, serviceId, pageable);
        return PageResponse.of(page, DtoMapper::toAlertResponse);
    }

    @Transactional(readOnly = true)
    public List<AlertDtos.AlertResponse> recentAlerts() {
        return alertRepository.findTop10ByOrderByTriggeredAtDesc().stream().map(DtoMapper::toAlertResponse).toList();
    }

    @Transactional
    public AlertDtos.AlertResponse acknowledge(Long id, String username) {
        Alert alert = alertRepository.findDetailedById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Alert " + id + " was not found"));
        if (alert.getStatus() == AlertStatus.ACKNOWLEDGED) {
            throw new ConflictException("Alert " + id + " is already acknowledged");
        }
        alert.setStatus(AlertStatus.ACKNOWLEDGED);
        alert.setAcknowledgedAt(Instant.now());
        alert.setAcknowledgedBy(username);
        Alert saved = alertRepository.save(alert);
        log.info("Alert {} acknowledged by '{}'", id, username);
        return DtoMapper.toAlertResponse(saved);
    }

    // ---------- Evaluation ----------

    /** Called after each health check. Evaluates SERVICE_DOWN and LATENCY rules for the service. */
    @Transactional
    public void evaluateAfterHealthCheck(MonitoredService service, HealthStatus status, Integer statusCode, int responseTimeMs) {
        List<AlertRule> rules = ruleRepository.findByEnabledTrue();
        Long serviceId = service.getId();
        for (AlertRule rule : rules) {
            Long ruleServiceId = rule.getService() != null ? rule.getService().getId() : null;
            if (ruleServiceId != null && !ruleServiceId.equals(serviceId)) {
                continue;
            }
            if (rule.getRuleType() == RuleType.SERVICE_DOWN && status == HealthStatus.DOWN) {
                String message = service.getName() + " is DOWN"
                        + (statusCode != null ? " (HTTP " + statusCode + ")" : " (no HTTP response)");
                trigger(rule, service, message, statusCode != null ? statusCode.doubleValue() : 0.0);
            } else if (rule.getRuleType() == RuleType.LATENCY && responseTimeMs > rule.getThresholdValue()) {
                String message = "Response time " + responseTimeMs + " ms is above threshold "
                        + stripTrailingZero(rule.getThresholdValue()) + " ms on " + service.getName();
                trigger(rule, service, message, (double) responseTimeMs);
            }
        }
    }

    /** Called after metrics are ingested. Evaluates ERROR_RATE rules for the service. */
    @Transactional
    public void evaluateAfterMetric(MonitoredService service) {
        List<AlertRule> rules = ruleRepository.findByEnabledTrue();
        Long serviceId = service.getId();
        for (AlertRule rule : rules) {
            if (rule.getRuleType() != RuleType.ERROR_RATE) {
                continue;
            }
            Long ruleServiceId = rule.getService() != null ? rule.getService().getId() : null;
            if (ruleServiceId != null && !ruleServiceId.equals(serviceId)) {
                continue;
            }
            Instant from = Instant.now().minus(rule.getWindowMinutes(), ChronoUnit.MINUTES);
            List<ApiMetric> metrics = metricRepository.findInWindow(from, serviceId);
            if (metrics.isEmpty()) {
                continue;
            }
            long errors = metrics.stream().filter(m -> m.getStatusCode() >= 500).count();
            double errorRate = Math.round(errors * 10000.0 / metrics.size()) / 100.0;
            if (errorRate > rule.getThresholdValue()) {
                String message = "Error rate " + errorRate + " percent is above threshold "
                        + stripTrailingZero(rule.getThresholdValue()) + " percent on " + service.getName();
                trigger(rule, service, message, errorRate);
            }
        }
    }

    private void trigger(AlertRule rule, MonitoredService service, String message, double value) {
        Instant dedupeSince = Instant.now().minus(Math.max(rule.getWindowMinutes(), 1), ChronoUnit.MINUTES);
        boolean exists = service.getId() == null
                ? alertRepository.existsByRuleIdAndServiceIdIsNullAndStatusAndTriggeredAtAfter(rule.getId(), AlertStatus.OPEN, dedupeSince)
                : alertRepository.existsByRuleIdAndServiceIdAndStatusAndTriggeredAtAfter(rule.getId(), service.getId(), AlertStatus.OPEN, dedupeSince);
        if (exists) {
            return;
        }
        Alert alert = Alert.builder()
                .rule(rule)
                .service(service)
                .message(message)
                .metricValue(value)
                .severity(rule.getSeverity())
                .status(AlertStatus.OPEN)
                .triggeredAt(Instant.now())
                .build();
        alertRepository.save(alert);
        log.warn("ALERT [{}] {} (rule '{}')", rule.getSeverity(), message, rule.getName());
    }

    private MonitoredService resolveService(Long serviceId) {
        if (serviceId == null) {
            return null;
        }
        return serviceRepository.findById(serviceId)
                .orElseThrow(() -> new ResourceNotFoundException("Service " + serviceId + " was not found"));
    }

    private String stripTrailingZero(double value) {
        return value == Math.rint(value) ? String.valueOf((long) value) : String.valueOf(value);
    }
}
