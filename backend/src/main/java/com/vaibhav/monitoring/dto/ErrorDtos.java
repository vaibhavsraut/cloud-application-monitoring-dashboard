package com.vaibhav.monitoring.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;

public class ErrorDtos {

    public record ErrorReportRequest(
            @NotNull(message = "serviceId is required") Long serviceId,
            @NotBlank(message = "exceptionType is required") @Size(max = 255) String exceptionType,
            @NotBlank(message = "message is required") @Size(max = 1000) String message,
            @Size(max = 8000) String stackTrace) {
    }

    public record ErrorEventResponse(
            Long id,
            Long serviceId,
            String serviceName,
            String fingerprint,
            String exceptionType,
            String message,
            String stackTraceSnippet,
            Integer occurrenceCount,
            Instant firstSeen,
            Instant lastSeen) {
    }
}
