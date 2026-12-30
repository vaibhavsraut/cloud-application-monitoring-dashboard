package com.vaibhav.monitoring.service;

import com.vaibhav.monitoring.dto.PageResponse;
import com.vaibhav.monitoring.dto.ServiceDtos;
import com.vaibhav.monitoring.entity.CheckResult;
import com.vaibhav.monitoring.entity.HealthStatus;
import com.vaibhav.monitoring.entity.MonitoredService;
import com.vaibhav.monitoring.mapper.DtoMapper;
import com.vaibhav.monitoring.repository.CheckResultRepository;
import com.vaibhav.monitoring.repository.MonitoredServiceRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.time.Instant;

@Service
public class HealthCheckService {

    private static final Logger log = LoggerFactory.getLogger(HealthCheckService.class);

    private final MonitoredServiceRepository serviceRepository;
    private final CheckResultRepository checkResultRepository;
    private final MonitoredServiceManager serviceManager;
    private final AlertService alertService;
    private final RestClient restClient;

    public HealthCheckService(MonitoredServiceRepository serviceRepository, CheckResultRepository checkResultRepository,
                              MonitoredServiceManager serviceManager, AlertService alertService, RestClient healthCheckRestClient) {
        this.serviceRepository = serviceRepository;
        this.checkResultRepository = checkResultRepository;
        this.serviceManager = serviceManager;
        this.alertService = alertService;
        this.restClient = healthCheckRestClient;
    }

    /** Runs one health check in its own transaction and returns the stored result. */
    @Transactional
    public ServiceDtos.CheckResultResponse checkOne(Long serviceId) {
        MonitoredService service = serviceManager.getEntity(serviceId);
        CheckResult result = performCheck(service);
        CheckResult saved = checkResultRepository.save(result);
        service.setLastStatus(result.getStatus());
        service.setLastCheckedAt(result.getCheckedAt());
        service.setLastResponseTimeMs(result.getResponseTimeMs());
        serviceRepository.save(service);
        alertService.evaluateAfterHealthCheck(service, result.getStatus(), result.getStatusCode(), result.getResponseTimeMs());
        log.info("Health check service='{}' status={} code={} time={}ms{}", service.getName(), result.getStatus(),
                result.getStatusCode(), result.getResponseTimeMs(),
                result.getErrorMessage() == null ? "" : " detail=" + result.getErrorMessage());
        return DtoMapper.toCheckResponse(saved);
    }

    /** Performs the HTTP call. Separated from persistence so it is easy to unit test. */
    public CheckResult performCheck(MonitoredService service) {
        Instant checkedAt = Instant.now();
        long start = System.nanoTime();
        Integer statusCode = null;
        String errorMessage = null;
        HealthStatus status;
        try {
            ResponseEntity<String> response = restClient.get()
                    .uri(service.healthUrl())
                    .retrieve()
                    .toEntity(String.class);
            statusCode = response.getStatusCode().value();
            if (statusCode.intValue() != service.getExpectedStatus().intValue()) {
                status = HealthStatus.DOWN;
                errorMessage = "Expected HTTP " + service.getExpectedStatus() + " but received HTTP " + statusCode;
            } else {
                status = HealthStatus.UP;
            }
        } catch (RestClientResponseException ex) {
            statusCode = ex.getStatusCode().value();
            status = HealthStatus.DOWN;
            errorMessage = "Received HTTP " + statusCode + " from health endpoint";
        } catch (ResourceAccessException ex) {
            status = HealthStatus.DOWN;
            errorMessage = truncate("No response from health endpoint: " + ex.getMessage(), 500);
        } catch (RuntimeException ex) {
            status = HealthStatus.DOWN;
            errorMessage = truncate("Health check failed: " + ex.getMessage(), 500);
        }
        int elapsedMs = (int) Math.min(Integer.MAX_VALUE, Math.round((System.nanoTime() - start) / 1_000_000.0));
        if (status == HealthStatus.UP && elapsedMs > service.getSlowThresholdMs()) {
            status = HealthStatus.SLOW;
            errorMessage = "Response time " + elapsedMs + " ms is above slow threshold " + service.getSlowThresholdMs() + " ms";
        }
        return CheckResult.builder()
                .service(service)
                .status(status)
                .statusCode(statusCode)
                .responseTimeMs(elapsedMs)
                .errorMessage(errorMessage)
                .checkedAt(checkedAt)
                .build();
    }

    @Transactional(readOnly = true)
    public PageResponse<ServiceDtos.CheckResultResponse> history(Long serviceId, Pageable pageable) {
        serviceManager.getEntity(serviceId);
        Pageable sorted = pageable.getSort().isSorted() ? pageable
                : PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), Sort.by(Sort.Direction.DESC, "checkedAt"));
        Page<CheckResult> page = checkResultRepository.findByServiceId(serviceId, sorted);
        return PageResponse.of(page, DtoMapper::toCheckResponse);
    }

    private String truncate(String value, int max) {
        if (value == null || value.length() <= max) {
            return value;
        }
        return value.substring(0, max);
    }
}
