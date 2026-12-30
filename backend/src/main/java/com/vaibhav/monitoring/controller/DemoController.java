package com.vaibhav.monitoring.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Small public endpoints that can be registered as monitored services in the local demo.
 * They let you see a real UP, SLOW or DOWN health check result without an external system.
 */
@RestController
@RequestMapping("/api/demo")
@Tag(name = "Demo targets")
public class DemoController {

    @GetMapping("/ok")
    @Operation(summary = "Always returns 200 quickly. Register as http://localhost:8080 + /api/demo/ok for an UP check")
    public Map<String, Object> ok() {
        return Map.of("status", "ok");
    }

    @GetMapping("/slow")
    @Operation(summary = "Sleeps for delayMs (max 10000) and returns 200. Use it to trigger a SLOW health check")
    public Map<String, Object> slow(@RequestParam(defaultValue = "1500") long delayMs) {
        long sleep = Math.min(Math.max(delayMs, 0), 10_000);
        try {
            Thread.sleep(sleep);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
        return Map.of("status", "ok", "delayedMs", sleep);
    }

    @GetMapping("/fail")
    @Operation(summary = "Always returns 503. Use it to trigger a DOWN health check and a SERVICE_DOWN alert")
    public ResponseEntity<Map<String, Object>> fail() {
        return ResponseEntity.status(503).body(Map.of("status", "unavailable"));
    }
}
