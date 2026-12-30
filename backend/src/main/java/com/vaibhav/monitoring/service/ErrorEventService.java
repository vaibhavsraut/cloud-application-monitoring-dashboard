package com.vaibhav.monitoring.service;

import com.vaibhav.monitoring.config.MonitoringProperties;
import com.vaibhav.monitoring.dto.ErrorDtos;
import com.vaibhav.monitoring.dto.PageResponse;
import com.vaibhav.monitoring.entity.ErrorEvent;
import com.vaibhav.monitoring.entity.MonitoredService;
import com.vaibhav.monitoring.exception.ResourceNotFoundException;
import com.vaibhav.monitoring.mapper.DtoMapper;
import com.vaibhav.monitoring.repository.ErrorEventRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;

@Service
public class ErrorEventService {

    private static final Logger log = LoggerFactory.getLogger(ErrorEventService.class);

    private final ErrorEventRepository errorRepository;
    private final MonitoredServiceManager serviceManager;
    private final MonitoringProperties properties;

    public ErrorEventService(ErrorEventRepository errorRepository, MonitoredServiceManager serviceManager, MonitoringProperties properties) {
        this.errorRepository = errorRepository;
        this.serviceManager = serviceManager;
        this.properties = properties;
    }

    /**
     * Records an error. Errors with the same service, exception type and normalized message
     * share a fingerprint, so repeated errors update the existing row instead of adding a new one.
     */
    @Transactional
    public ErrorDtos.ErrorEventResponse report(ErrorDtos.ErrorReportRequest request) {
        MonitoredService service = serviceManager.getEntity(request.serviceId());
        String fingerprint = fingerprint(service.getId(), request.exceptionType(), request.message());
        String snippet = truncate(request.stackTrace(), properties.getMaxStackTraceChars());
        Instant now = Instant.now();

        ErrorEvent event = errorRepository.findByServiceIdAndFingerprint(service.getId(), fingerprint).orElse(null);
        if (event == null) {
            event = ErrorEvent.builder()
                    .service(service)
                    .fingerprint(fingerprint)
                    .exceptionType(request.exceptionType().trim())
                    .message(request.message().trim())
                    .stackTraceSnippet(snippet)
                    .occurrenceCount(1)
                    .firstSeen(now)
                    .lastSeen(now)
                    .build();
            log.info("New error group service='{}' type='{}' fingerprint={}", service.getName(), event.getExceptionType(), fingerprint);
        } else {
            event.setOccurrenceCount(event.getOccurrenceCount() + 1);
            event.setLastSeen(now);
            if (snippet != null && !snippet.isBlank()) {
                event.setStackTraceSnippet(snippet);
            }
            log.debug("Error group service='{}' fingerprint={} count={}", service.getName(), fingerprint, event.getOccurrenceCount());
        }
        return DtoMapper.toErrorResponse(errorRepository.save(event));
    }

    @Transactional(readOnly = true)
    public PageResponse<ErrorDtos.ErrorEventResponse> search(Long serviceId, Integer minOccurrences, Instant from, String q, Pageable pageable) {
        Pageable sorted = pageable.getSort().isSorted() ? pageable
                : PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), Sort.by(Sort.Direction.DESC, "lastSeen"));
        String query = (q == null || q.isBlank()) ? null : q.trim();
        Page<ErrorEvent> page = errorRepository.search(serviceId, minOccurrences, from, query, sorted);
        return PageResponse.of(page, DtoMapper::toErrorResponse);
    }

    @Transactional(readOnly = true)
    public ErrorDtos.ErrorEventResponse get(Long id) {
        ErrorEvent event = errorRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Error event " + id + " was not found"));
        return DtoMapper.toErrorResponse(event);
    }

    /** Stable grouping key: sha256(serviceId|exceptionType|normalized message), first 16 hex chars. */
    public String fingerprint(Long serviceId, String exceptionType, String message) {
        String normalized = normalizeMessage(message);
        String source = serviceId + "|" + exceptionType.trim().toLowerCase() + "|" + normalized;
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(source.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash).substring(0, 16);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is not available", ex);
        }
    }

    /** Numbers, ids and extra spaces are ignored so that similar messages group together. */
    public String normalizeMessage(String message) {
        if (message == null) {
            return "";
        }
        return message.toLowerCase()
                .replaceAll("\\b[0-9a-f]{8,}\\b", "#")
                .replaceAll("\\d+", "#")
                .replaceAll("\\s+", " ")
                .trim();
    }

    private String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.length() <= max) {
            return trimmed;
        }
        return trimmed.substring(0, max) + "\n... (truncated)";
    }
}
