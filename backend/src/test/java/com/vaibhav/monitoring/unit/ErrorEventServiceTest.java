package com.vaibhav.monitoring.unit;

import com.vaibhav.monitoring.config.MonitoringProperties;
import com.vaibhav.monitoring.dto.ErrorDtos;
import com.vaibhav.monitoring.entity.ErrorEvent;
import com.vaibhav.monitoring.entity.MonitoredService;
import com.vaibhav.monitoring.repository.ErrorEventRepository;
import com.vaibhav.monitoring.service.ErrorEventService;
import com.vaibhav.monitoring.service.MonitoredServiceManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ErrorEventServiceTest {

    @Mock
    private ErrorEventRepository errorRepository;
    @Mock
    private MonitoredServiceManager serviceManager;

    private ErrorEventService service;
    private MonitoredService monitored;

    @BeforeEach
    void setUp() {
        MonitoringProperties properties = new MonitoringProperties();
        properties.setMaxStackTraceChars(100);
        service = new ErrorEventService(errorRepository, serviceManager, properties);
        monitored = MonitoredService.builder().id(7L).name("billing-api").build();
        lenient().when(serviceManager.getEntity(7L)).thenReturn(monitored);
        lenient().when(errorRepository.save(any(ErrorEvent.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void firstOccurrenceCreatesNewGroupedEvent() {
        when(errorRepository.findByServiceIdAndFingerprint(eq(7L), any())).thenReturn(Optional.empty());

        ErrorDtos.ErrorEventResponse response = service.report(
                new ErrorDtos.ErrorReportRequest(7L, "java.lang.IllegalStateException", "Order 1042 failed", "stack line 1"));

        ArgumentCaptor<ErrorEvent> captor = ArgumentCaptor.forClass(ErrorEvent.class);
        verify(errorRepository).save(captor.capture());
        ErrorEvent saved = captor.getValue();
        assertEquals(1, saved.getOccurrenceCount());
        assertEquals("billing-api", response.serviceName());
        assertNotNull(saved.getFirstSeen());
        assertEquals(saved.getFirstSeen(), saved.getLastSeen());
        assertEquals(16, saved.getFingerprint().length());
    }

    @Test
    void repeatedErrorWithDifferentNumbersUpdatesExistingGroup() {
        ErrorEvent existing = ErrorEvent.builder()
                .id(1L).service(monitored).fingerprint("abc").exceptionType("java.lang.IllegalStateException")
                .message("Order 1001 failed").occurrenceCount(4)
                .firstSeen(Instant.now().minusSeconds(600)).lastSeen(Instant.now().minusSeconds(60))
                .build();
        when(errorRepository.findByServiceIdAndFingerprint(7L, service.fingerprint(7L, "java.lang.IllegalStateException", "Order 1042 failed")))
                .thenReturn(Optional.of(existing));

        ErrorDtos.ErrorEventResponse response = service.report(
                new ErrorDtos.ErrorReportRequest(7L, "java.lang.IllegalStateException", "Order 1042 failed", null));

        assertEquals(5, response.occurrenceCount());
        assertEquals(1L, response.id());
        verify(errorRepository, never()).save(argThat(e -> e.getId() == null));
    }

    @Test
    void fingerprintIgnoresNumbersIdsAndWhitespace() {
        String a = service.fingerprint(1L, "SQLException", "Timeout after 3000 ms on order 12345");
        String b = service.fingerprint(1L, "SQLException", "  timeout   after 5000 ms on order 99999 ");
        assertEquals(a, b);
        assertNotEquals(a, service.fingerprint(1L, "SQLException", "Connection refused"));
        assertNotEquals(a, service.fingerprint(2L, "SQLException", "Timeout after 3000 ms on order 12345"));
    }

    @Test
    void longStackTraceIsTruncated() {
        when(errorRepository.findByServiceIdAndFingerprint(eq(7L), any())).thenReturn(Optional.empty());
        String stack = "x".repeat(500);
        ErrorDtos.ErrorEventResponse response = service.report(
                new ErrorDtos.ErrorReportRequest(7L, "java.lang.RuntimeException", "boom", stack));
        assertTrue(response.stackTraceSnippet().length() < 200);
        assertTrue(response.stackTraceSnippet().endsWith("(truncated)"));
    }
}
