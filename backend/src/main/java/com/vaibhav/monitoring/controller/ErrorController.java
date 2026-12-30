package com.vaibhav.monitoring.controller;

import com.vaibhav.monitoring.dto.ErrorDtos;
import com.vaibhav.monitoring.dto.PageResponse;
import com.vaibhav.monitoring.service.ErrorEventService;
import com.vaibhav.monitoring.util.PageRequestFactory;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;

@RestController
@RequestMapping("/api/errors")
@Tag(name = "Error monitoring")
public class ErrorController {

    private final ErrorEventService errorEventService;

    public ErrorController(ErrorEventService errorEventService) {
        this.errorEventService = errorEventService;
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Report an error. Errors with the same fingerprint are grouped into one event (ADMIN)")
    public ErrorDtos.ErrorEventResponse report(@Valid @RequestBody ErrorDtos.ErrorReportRequest request) {
        return errorEventService.report(request);
    }

    @GetMapping
    @Operation(summary = "List grouped error events with filters, pagination and sorting")
    public PageResponse<ErrorDtos.ErrorEventResponse> search(@RequestParam(required = false) Long serviceId,
                                                             @RequestParam(required = false) Integer minOccurrences,
                                                             @RequestParam(required = false) Instant from,
                                                             @RequestParam(required = false) String q,
                                                             @RequestParam(defaultValue = "0") int page,
                                                             @RequestParam(defaultValue = "10") int size,
                                                             @RequestParam(defaultValue = "lastSeen") String sort,
                                                             @RequestParam(defaultValue = "desc") String direction) {
        return errorEventService.search(serviceId, minOccurrences, from, q,
                PageRequestFactory.of(page, size, sort, direction,
                        java.util.Set.of("lastSeen", "firstSeen", "occurrenceCount", "exceptionType", "id"),
                        "lastSeen", org.springframework.data.domain.Sort.Direction.DESC));
    }

    @GetMapping("/{id}")
    public ErrorDtos.ErrorEventResponse get(@PathVariable Long id) {
        return errorEventService.get(id);
    }
}
