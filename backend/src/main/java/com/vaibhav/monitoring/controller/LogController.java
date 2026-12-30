package com.vaibhav.monitoring.controller;

import com.vaibhav.monitoring.dto.LogDtos;
import com.vaibhav.monitoring.dto.PageResponse;
import com.vaibhav.monitoring.entity.LogLevel;
import com.vaibhav.monitoring.service.LogService;
import com.vaibhav.monitoring.util.PageRequestFactory;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;

@RestController
@RequestMapping("/api/logs")
@Tag(name = "Log viewer")
public class LogController {

    private final LogService logService;

    public LogController(LogService logService) {
        this.logService = logService;
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Ingest one log line (ADMIN)")
    public LogDtos.LogEntryResponse ingest(@Valid @RequestBody LogDtos.LogEntryRequest request) {
        return logService.ingest(request);
    }

    @GetMapping
    @Operation(summary = "Search logs by service, level, time range and text, with pagination and sorting")
    public PageResponse<LogDtos.LogEntryResponse> search(@RequestParam(required = false) Long serviceId,
                                                          @RequestParam(required = false) LogLevel level,
                                                          @RequestParam(required = false) Instant from,
                                                          @RequestParam(required = false) Instant to,
                                                          @RequestParam(required = false) String q,
                                                          @RequestParam(defaultValue = "0") int page,
                                                          @RequestParam(defaultValue = "25") int size,
                                                          @RequestParam(defaultValue = "loggedAt") String sort,
                                                          @RequestParam(defaultValue = "desc") String direction) {
        return logService.search(serviceId, level, from, to, q,
                PageRequestFactory.of(page, size, sort, direction,
                        java.util.Set.of("loggedAt", "level", "id", "loggerName"), "loggedAt",
                        org.springframework.data.domain.Sort.Direction.DESC));
    }
}
