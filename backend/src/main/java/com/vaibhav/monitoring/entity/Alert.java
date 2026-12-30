package com.vaibhav.monitoring.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

@Entity
@Table(name = "alerts")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Alert {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "rule_id", nullable = false)
    private AlertRule rule;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "service_id")
    private MonitoredService service;

    @Column(nullable = false, length = 500)
    private String message;

    @Column(name = "metric_value", nullable = false)
    private Double metricValue;

    @Column(nullable = false, length = 10)
    private String severity;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 15)
    private AlertStatus status;

    @Column(name = "triggered_at", nullable = false)
    private Instant triggeredAt;

    @Column(name = "acknowledged_at")
    private Instant acknowledgedAt;

    @Column(name = "acknowledged_by", length = 60)
    private String acknowledgedBy;

    @PrePersist
    void onCreate() {
        if (triggeredAt == null) {
            triggeredAt = Instant.now();
        }
        if (status == null) {
            status = AlertStatus.OPEN;
        }
    }
}
