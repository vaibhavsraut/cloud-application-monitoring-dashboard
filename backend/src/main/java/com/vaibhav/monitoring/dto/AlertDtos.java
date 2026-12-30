package com.vaibhav.monitoring.dto;

import com.vaibhav.monitoring.entity.AlertStatus;
import com.vaibhav.monitoring.entity.RuleType;
import jakarta.validation.constraints.*;

import java.time.Instant;

public class AlertDtos {

    public record AlertRuleRequest(
            @NotBlank(message = "name is required") @Size(max = 120) String name,
            Long serviceId,
            @NotNull(message = "ruleType is required") RuleType ruleType,
            @NotNull(message = "thresholdValue is required") @DecimalMin(value = "0.0", message = "thresholdValue must be positive") Double thresholdValue,
            @Min(value = 1, message = "windowMinutes must be at least 1") @Max(value = 1440) Integer windowMinutes,
            @Pattern(regexp = "INFO|WARNING|CRITICAL", message = "severity must be INFO, WARNING or CRITICAL") String severity,
            Boolean enabled) {
    }

    public record AlertRuleResponse(
            Long id,
            String name,
            Long serviceId,
            String serviceName,
            RuleType ruleType,
            Double thresholdValue,
            Integer windowMinutes,
            String severity,
            boolean enabled,
            Instant createdAt) {
    }

    public record AlertResponse(
            Long id,
            Long ruleId,
            String ruleName,
            RuleType ruleType,
            Long serviceId,
            String serviceName,
            String message,
            Double metricValue,
            String severity,
            AlertStatus status,
            Instant triggeredAt,
            Instant acknowledgedAt,
            String acknowledgedBy) {
    }
}
