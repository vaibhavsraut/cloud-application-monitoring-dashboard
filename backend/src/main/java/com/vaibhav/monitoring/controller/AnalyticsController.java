package com.vaibhav.monitoring.controller;

import com.vaibhav.monitoring.dto.AnalyticsDtos;
import com.vaibhav.monitoring.service.AnalyticsService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/analytics")
@Tag(name = "Analytics")
public class AnalyticsController {

    private final AnalyticsService analyticsService;

    public AnalyticsController(AnalyticsService analyticsService) {
        this.analyticsService = analyticsService;
    }

    @GetMapping("/summary")
    @Operation(summary = "Dashboard cards: uptime, average and p95 latency, error rate, open alerts")
    public AnalyticsDtos.AnalyticsSummary summary(@RequestParam(defaultValue = "24") int hours) {
        return analyticsService.summary(hours);
    }

    @GetMapping("/uptime")
    @Operation(summary = "Uptime percentage per service per day")
    public AnalyticsDtos.UptimeResponse uptime(@RequestParam(defaultValue = "7") int days) {
        return analyticsService.uptime(days);
    }

    @GetMapping("/requests")
    @Operation(summary = "Hourly request count, error count and average latency")
    public AnalyticsDtos.RequestSeriesResponse requests(@RequestParam(defaultValue = "24") int hours) {
        return analyticsService.requestSeries(hours);
    }
}
