package com.vaibhav.monitoring.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public class AuthDtos {

    public record LoginRequest(
            @NotBlank(message = "username is required") @Size(max = 60) String username,
            @NotBlank(message = "password is required") @Size(max = 100) String password) {
    }

    public record LoginResponse(String token, String tokenType, long expiresInSeconds, String username, String role) {
    }

    public record UserResponse(Long id, String username, String role) {
    }
}
