package com.vaibhav.monitoring.unit;

import com.sun.net.httpserver.HttpServer;
import com.vaibhav.monitoring.dto.ServiceDtos;
import com.vaibhav.monitoring.entity.CheckResult;
import com.vaibhav.monitoring.entity.HealthStatus;
import com.vaibhav.monitoring.entity.MonitoredService;
import com.vaibhav.monitoring.repository.CheckResultRepository;
import com.vaibhav.monitoring.repository.MonitoredServiceRepository;
import com.vaibhav.monitoring.service.AlertService;
import com.vaibhav.monitoring.service.HealthCheckService;
import com.vaibhav.monitoring.service.MonitoredServiceManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class HealthCheckServiceTest {

    @Mock
    private MonitoredServiceRepository serviceRepository;
    @Mock
    private CheckResultRepository checkResultRepository;
    @Mock
    private MonitoredServiceManager serviceManager;
    @Mock
    private AlertService alertService;

    private HealthCheckService healthCheckService;
    private HttpServer server;
    private int port;
    private final AtomicInteger responseCode = new AtomicInteger(200);
    private final AtomicInteger delayMs = new AtomicInteger(0);
    private final AtomicReference<String> lastPath = new AtomicReference<>();

    @BeforeEach
    void setUp() throws IOException {
        healthCheckService = new HealthCheckService(serviceRepository, checkResultRepository, serviceManager, alertService, RestClient.builder().build());
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            lastPath.set(exchange.getRequestURI().getPath());
            try {
                Thread.sleep(delayMs.get());
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
            byte[] body = "{\"status\":\"ok\"}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(responseCode.get(), body.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(body);
            }
        });
        server.start();
        port = server.getAddress().getPort();
    }

    @AfterEach
    void tearDown() {
        server.stop(0);
    }

    private MonitoredService service(int slowThresholdMs, int expectedStatus) {
        return MonitoredService.builder().id(5L).name("billing-api")
                .baseUrl("http://127.0.0.1:" + port).healthPath("/health")
                .checkIntervalSeconds(60).slowThresholdMs(slowThresholdMs).expectedStatus(expectedStatus).enabled(true).build();
    }

    @Test
    void healthyEndpointWithFastResponseIsUp() {
        CheckResult result = healthCheckService.performCheck(service(1000, 200));
        assertEquals(HealthStatus.UP, result.getStatus());
        assertEquals(200, result.getStatusCode());
        assertEquals("/health", lastPath.get());
        assertNull(result.getErrorMessage());
    }

    @Test
    void unexpectedStatusCodeIsDown() {
        responseCode.set(503);
        CheckResult result = healthCheckService.performCheck(service(1000, 200));
        assertEquals(HealthStatus.DOWN, result.getStatus());
        assertEquals(503, result.getStatusCode());
        assertTrue(result.getErrorMessage().contains("HTTP 503"));
    }

    @Test
    void responseAboveSlowThresholdIsSlow() {
        delayMs.set(120);
        CheckResult result = healthCheckService.performCheck(service(30, 200));
        assertEquals(HealthStatus.SLOW, result.getStatus());
        assertEquals(200, result.getStatusCode());
        assertTrue(result.getResponseTimeMs() >= 100);
        assertTrue(result.getErrorMessage().contains("above slow threshold"));
    }

    @Test
    void unreachableEndpointIsDownWithoutStatusCode() {
        MonitoredService unreachable = MonitoredService.builder().id(6L).name("ghost-api")
                .baseUrl("http://127.0.0.1:1").healthPath("/health")
                .slowThresholdMs(1000).expectedStatus(200).enabled(true).build();
        CheckResult result = healthCheckService.performCheck(unreachable);
        assertEquals(HealthStatus.DOWN, result.getStatus());
        assertNull(result.getStatusCode());
        assertNotNull(result.getErrorMessage());
    }

    @Test
    void checkOneStoresResultUpdatesServiceAndEvaluatesAlerts() {
        MonitoredService service = service(1000, 200);
        when(serviceManager.getEntity(5L)).thenReturn(service);
        when(checkResultRepository.save(any(CheckResult.class))).thenAnswer(inv -> {
            CheckResult c = inv.getArgument(0);
            c.setId(11L);
            return c;
        });
        when(serviceRepository.save(any(MonitoredService.class))).thenAnswer(inv -> inv.getArgument(0));

        ServiceDtos.CheckResultResponse response = healthCheckService.checkOne(5L);

        assertEquals(11L, response.id());
        assertEquals(HealthStatus.UP, response.status());
        assertEquals(HealthStatus.UP, service.getLastStatus());
        assertNotNull(service.getLastCheckedAt());
        assertNotNull(service.getLastResponseTimeMs());
        verify(alertService).evaluateAfterHealthCheck(eq(service), eq(HealthStatus.UP), eq(200), anyInt());
    }
}
