package com.vaibhav.monitoring.service;

import com.vaibhav.monitoring.entity.MonitoredService;
import com.vaibhav.monitoring.repository.MonitoredServiceRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;

/**
 * Polls registered services on their own configured interval.
 * Each due service is checked in its own transaction. A failure in one check never stops the others.
 */
@Component
public class HealthCheckScheduler {

    private static final Logger log = LoggerFactory.getLogger(HealthCheckScheduler.class);

    private final MonitoredServiceRepository serviceRepository;
    private final HealthCheckService healthCheckService;

    public HealthCheckScheduler(MonitoredServiceRepository serviceRepository, HealthCheckService healthCheckService) {
        this.serviceRepository = serviceRepository;
        this.healthCheckService = healthCheckService;
    }

    @Scheduled(fixedDelayString = "${app.monitoring.scheduler-delay-ms:15000}", initialDelayString = "${app.monitoring.scheduler-initial-delay-ms:10000}")
    public void pollDueServices() {
        List<MonitoredService> due = dueServices(Instant.now());
        if (due.isEmpty()) {
            return;
        }
        log.debug("Health check scheduler: {} service(s) due", due.size());
        for (MonitoredService service : due) {
            try {
                healthCheckService.checkOne(service.getId());
            } catch (Exception ex) {
                log.error("Scheduled health check failed for service id={}", service.getId(), ex);
            }
        }
    }

    /** Returns enabled services whose last check is older than their configured interval. */
    public List<MonitoredService> dueServices(Instant now) {
        return serviceRepository.findByEnabledTrue().stream()
                .filter(s -> s.getLastCheckedAt() == null
                        || !s.getLastCheckedAt().plusSeconds(s.getCheckIntervalSeconds()).isAfter(now))
                .toList();
    }
}
