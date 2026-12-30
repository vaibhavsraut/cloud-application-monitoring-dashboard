package com.vaibhav.monitoring.controller;

import com.vaibhav.monitoring.dto.PageResponse;
import com.vaibhav.monitoring.dto.ServiceDtos;
import com.vaibhav.monitoring.service.HealthCheckService;
import com.vaibhav.monitoring.service.MonitoredServiceManager;
import com.vaibhav.monitoring.util.PageRequestFactory;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Set;

@RestController
@RequestMapping("/api/services")
@Tag(name = "Monitored services")
public class ServiceController {

    private static final Set<String> SORTABLE = Set.of("name", "lastStatus", "lastCheckedAt", "lastResponseTimeMs", "createdAt", "updatedAt");

    private final MonitoredServiceManager serviceManager;
    private final HealthCheckService healthCheckService;

    public ServiceController(MonitoredServiceManager serviceManager, HealthCheckService healthCheckService) {
        this.serviceManager = serviceManager;
        this.healthCheckService = healthCheckService;
    }

    @GetMapping
    @Operation(summary = "List registered services with optional search, enabled filter, pagination and sorting")
    public PageResponse<ServiceDtos.ServiceResponse> list(@RequestParam(required = false) String q,
                                                          @RequestParam(required = false) Boolean enabled,
                                                          @RequestParam(defaultValue = "0") int page,
                                                          @RequestParam(defaultValue = "10") int size,
                                                          @RequestParam(required = false) String sort,
                                                          @RequestParam(required = false) String direction) {
        PageRequest pageable = PageRequestFactory.of(page, size, sort, direction, SORTABLE, "name", Sort.Direction.ASC);
        return serviceManager.list(q, enabled, pageable);
    }

    @GetMapping("/all")
    @Operation(summary = "List all services without pagination (used by filters and dropdowns)")
    public List<ServiceDtos.ServiceResponse> all() {
        return serviceManager.listAll();
    }

    @GetMapping("/{id}")
    public ServiceDtos.ServiceResponse get(@PathVariable Long id) {
        return serviceManager.get(id);
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Register a new monitored service (ADMIN)")
    public ServiceDtos.ServiceResponse create(@Valid @RequestBody ServiceDtos.ServiceRequest request) {
        return serviceManager.create(request);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Update a monitored service (ADMIN)")
    public ServiceDtos.ServiceResponse update(@PathVariable Long id, @Valid @RequestBody ServiceDtos.ServiceRequest request) {
        return serviceManager.update(id, request);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Delete a monitored service and its checks, metrics, logs and alerts (ADMIN)")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        serviceManager.delete(id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/check")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Run a health check now and store the result (ADMIN)")
    public ServiceDtos.CheckResultResponse checkNow(@PathVariable Long id) {
        return healthCheckService.checkOne(id);
    }

    @GetMapping("/{id}/checks")
    @Operation(summary = "Health check history for one service, paginated")
    public PageResponse<ServiceDtos.CheckResultResponse> checks(@PathVariable Long id,
                                                                @RequestParam(defaultValue = "0") int page,
                                                                @RequestParam(defaultValue = "20") int size) {
        return healthCheckService.history(id, PageRequestFactory.of(page, size));
    }
}
