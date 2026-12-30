package com.vaibhav.monitoring.service;

import com.vaibhav.monitoring.dto.LogDtos;
import com.vaibhav.monitoring.dto.PageResponse;
import com.vaibhav.monitoring.entity.LogLevel;
import com.vaibhav.monitoring.entity.MonitoredService;
import com.vaibhav.monitoring.entity.ServiceLog;
import com.vaibhav.monitoring.mapper.DtoMapper;
import com.vaibhav.monitoring.repository.ServiceLogRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

@Service
public class LogService {

    private static final Logger log = LoggerFactory.getLogger(LogService.class);
    private static final java.util.Set<String> SORTABLE = java.util.Set.of("loggedAt", "level", "id", "loggerName");

    private final ServiceLogRepository logRepository;
    private final MonitoredServiceManager serviceManager;

    public LogService(ServiceLogRepository logRepository, MonitoredServiceManager serviceManager) {
        this.logRepository = logRepository;
        this.serviceManager = serviceManager;
    }

    @Transactional
    public LogDtos.LogEntryResponse ingest(LogDtos.LogEntryRequest request) {
        MonitoredService service = serviceManager.getEntity(request.serviceId());
        ServiceLog entry = ServiceLog.builder()
                .service(service)
                .level(request.level())
                .loggerName(request.loggerName() == null || request.loggerName().isBlank() ? "app" : request.loggerName().trim())
                .message(request.message().trim())
                .loggedAt(request.loggedAt() == null ? Instant.now() : request.loggedAt())
                .build();
        ServiceLog saved = logRepository.save(entry);
        log.debug("Ingested {} log line for service='{}'", saved.getLevel(), service.getName());
        return DtoMapper.toLogResponse(saved);
    }

    @Transactional(readOnly = true)
    public PageResponse<LogDtos.LogEntryResponse> search(Long serviceId, LogLevel level, Instant from, Instant to, String q, Pageable pageable) {
        if (from != null && to != null && from.isAfter(to)) {
            throw new com.vaibhav.monitoring.exception.ApiException(org.springframework.http.HttpStatus.BAD_REQUEST,
                    "from must be before to");
        }
        Pageable sorted = sanitize(pageable);
        String query = (q == null || q.isBlank()) ? null : q.trim();
        Page<ServiceLog> page = logRepository.search(serviceId, level, from, to, query, sorted);
        return PageResponse.of(page, DtoMapper::toLogResponse);
    }

    /** Only whitelisted sort fields are accepted, so a bad sort parameter returns 400 instead of a SQL error. */
    private Pageable sanitize(Pageable pageable) {
        if (!pageable.getSort().isSorted()) {
            return PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), Sort.by(Sort.Direction.DESC, "loggedAt"));
        }
        List<Sort.Order> orders = pageable.getSort().stream()
                .filter(order -> SORTABLE.contains(order.getProperty()))
                .toList();
        if (orders.isEmpty()) {
            throw new com.vaibhav.monitoring.exception.ApiException(org.springframework.http.HttpStatus.BAD_REQUEST,
                    "Unsupported sort field. Allowed: " + SORTABLE);
        }
        return PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), Sort.by(orders));
    }
}
