package com.vaibhav.monitoring.unit;

import com.vaibhav.monitoring.dto.ServiceDtos;
import com.vaibhav.monitoring.entity.MonitoredService;
import com.vaibhav.monitoring.exception.ConflictException;
import com.vaibhav.monitoring.exception.ResourceNotFoundException;
import com.vaibhav.monitoring.repository.MonitoredServiceRepository;
import com.vaibhav.monitoring.service.MonitoredServiceManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class MonitoredServiceManagerTest {

    @Mock
    private MonitoredServiceRepository repository;
    private MonitoredServiceManager manager;

    @BeforeEach
    void setUp() {
        manager = new MonitoredServiceManager(repository);
    }

    @Test
    void createAppliesDefaultsAndNormalizesUrl() {
        when(repository.existsByNameIgnoreCase("orders-api")).thenReturn(false);
        when(repository.save(any(MonitoredService.class))).thenAnswer(inv -> {
            MonitoredService s = inv.getArgument(0);
            s.setId(3L);
            return s;
        });

        ServiceDtos.ServiceResponse response = manager.create(
                new ServiceDtos.ServiceRequest("  orders-api ", "https://orders.example.com/", null, null, null, null, null));

        ArgumentCaptor<MonitoredService> captor = ArgumentCaptor.forClass(MonitoredService.class);
        verify(repository).save(captor.capture());
        MonitoredService saved = captor.getValue();
        assertEquals("orders-api", saved.getName());
        assertEquals("https://orders.example.com", saved.getBaseUrl());
        assertEquals("/health", saved.getHealthPath());
        assertEquals(60, saved.getCheckIntervalSeconds());
        assertEquals(1000, saved.getSlowThresholdMs());
        assertEquals(200, saved.getExpectedStatus());
        assertTrue(saved.isEnabled());
        assertEquals("https://orders.example.com/health", saved.healthUrl());
        assertEquals(3L, response.id());
    }

    @Test
    void duplicateNameIsRejected() {
        when(repository.existsByNameIgnoreCase("orders-api")).thenReturn(true);
        assertThrows(ConflictException.class, () -> manager.create(
                new ServiceDtos.ServiceRequest("orders-api", "https://orders.example.com", "/health", 60, 1000, 200, true)));
        verify(repository, never()).save(any());
    }

    @Test
    void unknownServiceThrowsNotFound() {
        when(repository.findById(404L)).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class, () -> manager.get(404L));
        assertThrows(ResourceNotFoundException.class, () -> manager.delete(404L));
    }

    @Test
    void updateKeepsExistingValuesForOmittedFields() {
        MonitoredService existing = MonitoredService.builder().id(5L).name("orders-api").baseUrl("https://old.example.com")
                .healthPath("/health").checkIntervalSeconds(90).slowThresholdMs(800).expectedStatus(200).enabled(true).build();
        when(repository.findById(5L)).thenReturn(Optional.of(existing));
        when(repository.findByNameIgnoreCase("orders-api")).thenReturn(Optional.of(existing));
        when(repository.save(any(MonitoredService.class))).thenAnswer(inv -> inv.getArgument(0));

        ServiceDtos.ServiceResponse response = manager.update(5L,
                new ServiceDtos.ServiceRequest("orders-api", "https://new.example.com", "/ready", 30, null, null, false));

        assertEquals("https://new.example.com", response.baseUrl());
        assertEquals("/ready", response.healthPath());
        assertEquals(30, response.checkIntervalSeconds());
        assertEquals(800, response.slowThresholdMs());
        assertFalse(response.enabled());
    }
}
