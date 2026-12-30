package com.vaibhav.monitoring.service;

import com.vaibhav.monitoring.dto.PageResponse;
import com.vaibhav.monitoring.dto.ServiceDtos;
import com.vaibhav.monitoring.entity.MonitoredService;
import com.vaibhav.monitoring.exception.ConflictException;
import com.vaibhav.monitoring.exception.ResourceNotFoundException;
import com.vaibhav.monitoring.mapper.DtoMapper;
import com.vaibhav.monitoring.repository.AlertRepository;
import com.vaibhav.monitoring.repository.AlertRuleRepository;
import com.vaibhav.monitoring.repository.ApiMetricRepository;
import com.vaibhav.monitoring.repository.CheckResultRepository;
import com.vaibhav.monitoring.repository.ErrorEventRepository;
import com.vaibhav.monitoring.repository.MonitoredServiceRepository;
import com.vaibhav.monitoring.repository.ServiceLogRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class MonitoredServiceManager {

    private static final Logger log = LoggerFactory.getLogger(MonitoredServiceManager.class);

    private final MonitoredServiceRepository repository;
    private final AlertRepository alertRepository;
    private final AlertRuleRepository ruleRepository;
    private final CheckResultRepository checkResultRepository;
    private final ApiMetricRepository metricRepository;
    private final ErrorEventRepository errorRepository;
    private final ServiceLogRepository logRepository;

    @org.springframework.beans.factory.annotation.Autowired
    public MonitoredServiceManager(MonitoredServiceRepository repository, AlertRepository alertRepository,
                                   AlertRuleRepository ruleRepository, CheckResultRepository checkResultRepository,
                                   ApiMetricRepository metricRepository, ErrorEventRepository errorRepository,
                                   ServiceLogRepository logRepository) {
        this.repository = repository;
        this.alertRepository = alertRepository;
        this.ruleRepository = ruleRepository;
        this.checkResultRepository = checkResultRepository;
        this.metricRepository = metricRepository;
        this.errorRepository = errorRepository;
        this.logRepository = logRepository;
    }

    /** Convenience constructor used by unit tests that only exercise registry logic. */
    public MonitoredServiceManager(MonitoredServiceRepository repository) {
        this(repository, null, null, null, null, null, null);
    }

    @Transactional(readOnly = true)
    public PageResponse<ServiceDtos.ServiceResponse> list(String q, Boolean enabled, Pageable pageable) {
        String query = (q == null || q.isBlank()) ? null : q.trim();
        Page<MonitoredService> page = repository.search(query, enabled, pageable);
        return PageResponse.of(page, DtoMapper::toServiceResponse);
    }

    @Transactional(readOnly = true)
    public List<ServiceDtos.ServiceResponse> listAll() {
        return repository.findAll(org.springframework.data.domain.Sort.by("name")).stream()
                .map(DtoMapper::toServiceResponse).toList();
    }

    @Transactional(readOnly = true)
    public ServiceDtos.ServiceResponse get(Long id) {
        return DtoMapper.toServiceResponse(getEntity(id));
    }

    @Transactional(readOnly = true)
    public MonitoredService getEntity(Long id) {
        return repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Service " + id + " was not found"));
    }

    @Transactional
    public ServiceDtos.ServiceResponse create(ServiceDtos.ServiceRequest request) {
        String name = request.name().trim();
        if (repository.existsByNameIgnoreCase(name)) {
            throw new ConflictException("A service named '" + name + "' already exists");
        }
        MonitoredService service = MonitoredService.builder()
                .name(name)
                .baseUrl(trimTrailingSlash(request.baseUrl().trim()))
                .healthPath(request.healthPath() == null ? "/health" : request.healthPath().trim())
                .checkIntervalSeconds(request.checkIntervalSeconds() == null ? 60 : request.checkIntervalSeconds())
                .slowThresholdMs(request.slowThresholdMs() == null ? 1000 : request.slowThresholdMs())
                .expectedStatus(request.expectedStatus() == null ? 200 : request.expectedStatus())
                .enabled(request.enabled() == null || request.enabled())
                .build();
        MonitoredService saved = repository.save(service);
        log.info("Registered monitored service '{}' (id={}, url={})", saved.getName(), saved.getId(), saved.healthUrl());
        return DtoMapper.toServiceResponse(saved);
    }

    @Transactional
    public ServiceDtos.ServiceResponse update(Long id, ServiceDtos.ServiceRequest request) {
        MonitoredService service = getEntity(id);
        String name = request.name().trim();
        repository.findByNameIgnoreCase(name).ifPresent(other -> {
            if (!other.getId().equals(id)) {
                throw new ConflictException("A service named '" + name + "' already exists");
            }
        });
        service.setName(name);
        service.setBaseUrl(trimTrailingSlash(request.baseUrl().trim()));
        service.setHealthPath(request.healthPath() == null ? service.getHealthPath() : request.healthPath().trim());
        service.setCheckIntervalSeconds(request.checkIntervalSeconds() == null ? service.getCheckIntervalSeconds() : request.checkIntervalSeconds());
        service.setSlowThresholdMs(request.slowThresholdMs() == null ? service.getSlowThresholdMs() : request.slowThresholdMs());
        service.setExpectedStatus(request.expectedStatus() == null ? service.getExpectedStatus() : request.expectedStatus());
        if (request.enabled() != null) {
            service.setEnabled(request.enabled());
        }
        MonitoredService saved = repository.save(service);
        log.info("Updated monitored service '{}' (id={})", saved.getName(), saved.getId());
        return DtoMapper.toServiceResponse(saved);
    }

    @Transactional
    public void delete(Long id) {
        MonitoredService service = getEntity(id);
        // Child rows are removed explicitly so the behaviour is the same on MySQL and on the H2 test database.
        if (alertRepository != null) {
            alertRepository.deleteByServiceId(id);
            ruleRepository.deleteByServiceId(id);
            checkResultRepository.deleteByServiceId(id);
            metricRepository.deleteByServiceId(id);
            errorRepository.deleteByServiceId(id);
            logRepository.deleteByServiceId(id);
        }
        repository.delete(service);
        log.info("Deleted monitored service '{}' (id={})", service.getName(), id);
    }

    private String trimTrailingSlash(String url) {
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }
}
