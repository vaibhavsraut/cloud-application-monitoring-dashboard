package com.vaibhav.monitoring.dto;

import com.vaibhav.monitoring.entity.LogLevel;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;

public class LogDtos {

    public record LogEntryRequest(
            @NotNull(message = "serviceId is required") Long serviceId,
            @NotNull(message = "level is required") LogLevel level,
            @Size(max = 150) String loggerName,
            @NotBlank(message = "message is required") @Size(max = 2000) String message,
            Instant loggedAt) {
    }

    public record LogEntryResponse(
            Long id,
            Long serviceId,
            String serviceName,
            LogLevel level,
            String loggerName,
            String message,
            Instant loggedAt) {
    }
}
