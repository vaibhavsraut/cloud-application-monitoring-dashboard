package com.vaibhav.monitoring.service;

import com.vaibhav.monitoring.dto.AuthDtos;
import com.vaibhav.monitoring.entity.AppUser;
import com.vaibhav.monitoring.exception.ResourceNotFoundException;
import com.vaibhav.monitoring.repository.AppUserRepository;
import com.vaibhav.monitoring.security.JwtService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);

    private final AuthenticationManager authenticationManager;
    private final AppUserRepository userRepository;
    private final JwtService jwtService;

    public AuthService(AuthenticationManager authenticationManager, AppUserRepository userRepository, JwtService jwtService) {
        this.authenticationManager = authenticationManager;
        this.userRepository = userRepository;
        this.jwtService = jwtService;
    }

    @Transactional(readOnly = true)
    public AuthDtos.LoginResponse login(AuthDtos.LoginRequest request) {
        authenticationManager.authenticate(new UsernamePasswordAuthenticationToken(request.username(), request.password()));
        AppUser user = userRepository.findByUsername(request.username())
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        String token = jwtService.generateToken(user.getUsername(), user.getRole());
        log.info("User '{}' logged in with role {}", user.getUsername(), user.getRole());
        return new AuthDtos.LoginResponse(token, "Bearer", jwtService.getExpirationSeconds(), user.getUsername(), user.getRole());
    }

    @Transactional(readOnly = true)
    public AuthDtos.UserResponse currentUser(String username) {
        AppUser user = userRepository.findByUsername(username)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        return new AuthDtos.UserResponse(user.getId(), user.getUsername(), user.getRole());
    }
}
