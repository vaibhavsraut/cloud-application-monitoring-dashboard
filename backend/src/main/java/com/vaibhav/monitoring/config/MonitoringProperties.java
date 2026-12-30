package com.vaibhav.monitoring.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "app.monitoring")
public class MonitoringProperties {

    private long schedulerDelayMs = 15000;
    private int connectTimeoutMs = 2000;
    private int readTimeoutMs = 3000;
    private int maxStackTraceChars = 4000;

    public long getSchedulerDelayMs() {
        return schedulerDelayMs;
    }

    public void setSchedulerDelayMs(long schedulerDelayMs) {
        this.schedulerDelayMs = schedulerDelayMs;
    }

    public int getConnectTimeoutMs() {
        return connectTimeoutMs;
    }

    public void setConnectTimeoutMs(int connectTimeoutMs) {
        this.connectTimeoutMs = connectTimeoutMs;
    }

    public int getReadTimeoutMs() {
        return readTimeoutMs;
    }

    public void setReadTimeoutMs(int readTimeoutMs) {
        this.readTimeoutMs = readTimeoutMs;
    }

    public int getMaxStackTraceChars() {
        return maxStackTraceChars;
    }

    public void setMaxStackTraceChars(int maxStackTraceChars) {
        this.maxStackTraceChars = maxStackTraceChars;
    }
}
