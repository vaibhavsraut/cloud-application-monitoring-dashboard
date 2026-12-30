package com.vaibhav.monitoring.dto;

import com.vaibhav.monitoring.entity.HealthStatus;
import jakarta.validation.constraints.*;

import java.time.Instant;

public class ServiceDtos {

    public record ServiceRequest(
            @NotBlank(message = "name is required") @Size(max = 100) String name,
            @NotBlank(message = "baseUrl is required") @Size(max = 500)
            @Pattern(regexp = "^https?://.+", message = "baseUrl must start with http:// or https://") String baseUrl,
            @Size(max = 255) @Pattern(regexp = "^/.*", message = "healthPath must start with /") String healthPath,
            @Min(value = 10, message = "checkIntervalSeconds must be at least 10")
            @Max(value = 86400, message = "checkIntervalSeconds must be at most 86400") Integer checkIntervalSeconds,
            @Min(value = 50, message = "slowThresholdMs must be at least 50")
            @Max(value = 60000, message = "slowThresholdMs must be at most 60000") Integer slowThresholdMs,
            @Min(100) @Max(599) Integer expectedStatus,
            Boolean enabled) {
    }

    public record ServiceResponse(
            Long id,
            String name,
            String baseUrl,
            String healthPath,
            Integer checkIntervalSeconds,
            Integer slowThresholdMs,
            Integer expectedStatus,
            boolean enabled,
            HealthStatus lastStatus,
            Instant lastCheckedAt,
            Integer lastResponseTimeMs,
            Instant createdAt,
            Instant updatedAt) {
    }

    public record CheckResultResponse(
            Long id,
            Long serviceId,
            String serviceName,
            HealthStatus status,
            Integer statusCode,
            Integer responseTimeMs,
            String errorMessage,
            Instant checkedAt) {
    }
}
