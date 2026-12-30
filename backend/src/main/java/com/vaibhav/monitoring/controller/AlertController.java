package com.vaibhav.monitoring.controller;

import com.vaibhav.monitoring.dto.AlertDtos;
import com.vaibhav.monitoring.dto.PageResponse;
import com.vaibhav.monitoring.entity.AlertStatus;
import com.vaibhav.monitoring.service.AlertService;
import com.vaibhav.monitoring.util.PageRequestFactory;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@Tag(name = "Alerts and alert rules")
public class AlertController {

    private final AlertService alertService;

    public AlertController(AlertService alertService) {
        this.alertService = alertService;
    }

    @GetMapping("/api/alerts")
    @Operation(summary = "Alert feed with optional status and service filters")
    public PageResponse<AlertDtos.AlertResponse> alerts(@RequestParam(required = false) AlertStatus status,
                                                        @RequestParam(required = false) Long serviceId,
                                                        @RequestParam(defaultValue = "0") int page,
                                                        @RequestParam(defaultValue = "10") int size,
                                                        @RequestParam(defaultValue = "triggeredAt") String sort,
                                                        @RequestParam(defaultValue = "desc") String direction) {
        return alertService.listAlerts(status, serviceId,
                PageRequestFactory.of(page, size, sort, direction,
                        java.util.Set.of("triggeredAt", "status", "severity", "id"), "triggeredAt",
                        org.springframework.data.domain.Sort.Direction.DESC));
    }

    @GetMapping("/api/alerts/recent")
    @Operation(summary = "Ten most recent alerts")
    public List<AlertDtos.AlertResponse> recentAlerts() {
        return alertService.recentAlerts();
    }

    @PostMapping("/api/alerts/{id}/acknowledge")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Acknowledge an open alert (ADMIN)")
    public AlertDtos.AlertResponse acknowledge(@PathVariable Long id, Authentication authentication) {
        return alertService.acknowledge(id, authentication.getName());
    }

    @GetMapping("/api/alert-rules")
    @Operation(summary = "List alert rules")
    public List<AlertDtos.AlertRuleResponse> rules() {
        return alertService.listRules();
    }

    @PostMapping("/api/alert-rules")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create an alert rule (ADMIN)")
    public AlertDtos.AlertRuleResponse createRule(@Valid @RequestBody AlertDtos.AlertRuleRequest request) {
        return alertService.createRule(request);
    }

    @PutMapping("/api/alert-rules/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Update an alert rule (ADMIN)")
    public AlertDtos.AlertRuleResponse updateRule(@PathVariable Long id, @Valid @RequestBody AlertDtos.AlertRuleRequest request) {
        return alertService.updateRule(id, request);
    }

    @DeleteMapping("/api/alert-rules/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Delete an alert rule and its alerts (ADMIN)")
    public ResponseEntity<Void> deleteRule(@PathVariable Long id) {
        alertService.deleteRule(id);
        return ResponseEntity.noContent().build();
    }
}
