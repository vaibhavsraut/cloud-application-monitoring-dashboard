package com.vaibhav.monitoring.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.vaibhav.monitoring.entity.AppUser;
import com.vaibhav.monitoring.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@ActiveProfiles("test")
class MonitoringApiIntegrationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private AppUserRepository userRepository;
    @Autowired
    private AlertRepository alertRepository;
    @Autowired
    private AlertRuleRepository ruleRepository;
    @Autowired
    private ServiceLogRepository logRepository;
    @Autowired
    private ErrorEventRepository errorRepository;
    @Autowired
    private ApiMetricRepository metricRepository;
    @Autowired
    private CheckResultRepository checkResultRepository;
    @Autowired
    private MonitoredServiceRepository serviceRepository;
    @LocalServerPort
    private int port;

    @BeforeEach
    void setUp() {
        alertRepository.deleteAll();
        ruleRepository.deleteAll();
        logRepository.deleteAll();
        errorRepository.deleteAll();
        metricRepository.deleteAll();
        checkResultRepository.deleteAll();
        serviceRepository.deleteAll();
        userRepository.deleteAll();
        userRepository.save(AppUser.builder().username("admin").passwordHash(passwordEncoder.encode("admin123")).role("ADMIN").build());
        userRepository.save(AppUser.builder().username("viewer").passwordHash(passwordEncoder.encode("viewer123")).role("VIEWER").build());
    }

    // ---------- helpers ----------

    private String login(String username, String password) throws Exception {
        String body = objectMapper.writeValueAsString(Map.of("username", username, "password", password));
        MvcResult result = mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("token").asText();
    }

    private String admin() throws Exception {
        return login("admin", "admin123");
    }

    private long createService(String token, String name, String baseUrl, String path, int slowThresholdMs) throws Exception {
        Map<String, Object> body = Map.of("name", name, "baseUrl", baseUrl, "healthPath", path,
                "checkIntervalSeconds", 3600, "slowThresholdMs", slowThresholdMs, "expectedStatus", 200, "enabled", true);
        MvcResult result = mockMvc.perform(post("/api/services").header("Authorization", "Bearer " + admin())
                        .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asLong();
    }

    private String localUrl() {
        return "http://127.0.0.1:" + port;
    }

    // ---------- auth and security ----------

    @Test
    void loginReturnsJwtAndRejectsBadCredentials() throws Exception {
        String token = admin();
        assertFalse(token.isBlank());
        assertTrue(token.split("\\.").length == 3);

        mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("admin"))
                .andExpect(jsonPath("$.role").value("ADMIN"));

        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"admin\",\"password\":\"wrong-password\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid username or password"));

        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"\",\"password\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.username").exists())
                .andExpect(jsonPath("$.fieldErrors.password").exists());
    }

    @Test
    void protectedEndpointsRejectMissingOrInvalidToken() throws Exception {
        mockMvc.perform(get("/api/services")).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("Unauthorized"));
        mockMvc.perform(get("/api/services").header("Authorization", "Bearer not.a.token"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/services").header("Authorization", "Bearer " + admin() + "tampered"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/v3/api-docs")).andExpect(status().isOk());
    }

    @Test
    void viewerCanReadButCannotWrite() throws Exception {
        long serviceId = createService(admin(), "orders-api", localUrl(), "/api/demo/ok", 500);
        String viewerToken = login("viewer", "viewer123");

        mockMvc.perform(get("/api/services").header("Authorization", "Bearer " + viewerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1));

        mockMvc.perform(post("/api/services").header("Authorization", "Bearer " + viewerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"x\",\"baseUrl\":\"http://localhost:9000\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("Forbidden"));

        mockMvc.perform(post("/api/services/" + serviceId + "/check").header("Authorization", "Bearer " + viewerToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/alerts/1/acknowledge").header("Authorization", "Bearer " + viewerToken))
                .andExpect(status().isForbidden());
    }

    @Test
    void invalidAndDuplicateServiceInputIsRejected() throws Exception {
        String token = admin();
        mockMvc.perform(post("/api/services").header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"\",\"baseUrl\":\"ftp://bad\",\"checkIntervalSeconds\":1}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.name").exists())
                .andExpect(jsonPath("$.fieldErrors.baseUrl").exists())
                .andExpect(jsonPath("$.fieldErrors.checkIntervalSeconds").exists());

        createService(token, "orders-api", localUrl(), "/api/demo/ok", 500);
        mockMvc.perform(post("/api/services").header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"ORDERS-API\",\"baseUrl\":\"http://localhost:9000\"}"))
                .andExpect(status().isConflict());

        mockMvc.perform(get("/api/services/999999").header("Authorization", "Bearer " + token))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/services?sort=passwordHash").header("Authorization", "Bearer " + token))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/services?size=500").header("Authorization", "Bearer " + token))
                .andExpect(status().isBadRequest());
    }

    // ---------- health checks and alerts ----------

    @Test
    void healthChecksDetectUpSlowAndDownAndFireRules() throws Exception {
        String token = admin();
        long okId = createService(token, "local-ok", localUrl(), "/api/demo/ok", 500);
        long slowId = createService(token, "local-slow", localUrl(), "/api/demo/slow?delayMs=350", 100);
        long failId = createService(token, "local-fail", localUrl(), "/api/demo/fail", 500);

        mockMvc.perform(post("/api/alert-rules").header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Any service down\",\"ruleType\":\"SERVICE_DOWN\",\"thresholdValue\":1,\"windowMinutes\":5,\"severity\":\"CRITICAL\",\"enabled\":true}"))
                .andExpect(status().isCreated());
        mockMvc.perform(post("/api/alert-rules").header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Slow response\",\"serviceId\":" + slowId + ",\"ruleType\":\"LATENCY\",\"thresholdValue\":100,\"windowMinutes\":5,\"severity\":\"WARNING\",\"enabled\":true}"))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/services/" + okId + "/check").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.statusCode").value(200));

        mockMvc.perform(post("/api/services/" + slowId + "/check").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SLOW"));

        mockMvc.perform(post("/api/services/" + failId + "/check").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DOWN"))
                .andExpect(jsonPath("$.statusCode").value(503));

        // A second failing check must not create a duplicate alert.
        mockMvc.perform(post("/api/services/" + failId + "/check").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/services/" + failId).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lastStatus").value("DOWN"))
                .andExpect(jsonPath("$.lastCheckedAt").exists())
                .andExpect(jsonPath("$.lastResponseTimeMs").isNumber());

        MvcResult feed = mockMvc.perform(get("/api/alerts?status=OPEN&size=20").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode alerts = objectMapper.readTree(feed.getResponse().getContentAsString()).get("content");
        assertEquals(2, alerts.size(), "expected one SERVICE_DOWN alert and one LATENCY alert");
        List<String> types = new ArrayList<>();
        List<String> severities = new ArrayList<>();
        alerts.forEach(a -> {
            types.add(a.get("ruleType").asText());
            severities.add(a.get("severity").asText());
        });
        assertTrue(types.contains("SERVICE_DOWN"));
        assertTrue(types.contains("LATENCY"));
        assertTrue(severities.contains("CRITICAL"));
        assertTrue(severities.contains("WARNING"));

        long alertId = alerts.get(0).get("id").asLong();
        mockMvc.perform(post("/api/alerts/" + alertId + "/acknowledge").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACKNOWLEDGED"))
                .andExpect(jsonPath("$.acknowledgedBy").value("admin"))
                .andExpect(jsonPath("$.acknowledgedAt").exists());
        mockMvc.perform(post("/api/alerts/" + alertId + "/acknowledge").header("Authorization", "Bearer " + token))
                .andExpect(status().isConflict());
        mockMvc.perform(post("/api/alerts/999999/acknowledge").header("Authorization", "Bearer " + token))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/services/" + okId + "/checks?page=0&size=5").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].serviceName").value("local-ok"));
    }

    // ---------- metrics, errors, logs ----------

    @Test
    void metricsErrorsAndLogsWorkWithFiltersPagingAndErrorRateAlerts() throws Exception {
        String token = admin();
        long serviceId = createService(token, "payments-api", localUrl(), "/api/demo/ok", 500);

        mockMvc.perform(post("/api/alert-rules").header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Error rate over 20 percent\",\"serviceId\":" + serviceId + ",\"ruleType\":\"ERROR_RATE\",\"thresholdValue\":20,\"windowMinutes\":15,\"severity\":\"CRITICAL\",\"enabled\":true}"))
                .andExpect(status().isCreated());

        for (int i = 0; i < 10; i++) {
            int status = i < 3 ? 500 : 200;
            int latency = (i + 1) * 100;
            mockMvc.perform(post("/api/metrics").header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"serviceId\":" + serviceId + ",\"endpoint\":\"/api/payments\",\"method\":\"GET\",\"statusCode\":" + status + ",\"responseTimeMs\":" + latency + "}"))
                    .andExpect(status().isCreated());
            mockMvc.perform(post("/api/metrics").header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"serviceId\":" + serviceId + ",\"endpoint\":\"/api/orders\",\"method\":\"POST\",\"statusCode\":200,\"responseTimeMs\":60}"))
                    .andExpect(status().isCreated());
        }

        mockMvc.perform(get("/api/metrics/summary?serviceId=" + serviceId + "&hours=24").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalRequests").value(20))
                .andExpect(jsonPath("$.totalErrors").value(3))
                .andExpect(jsonPath("$.errorRate").value(15.0))
                .andExpect(jsonPath("$.p50Ms").isNumber())
                .andExpect(jsonPath("$.p95Ms").isNumber());

        mockMvc.perform(get("/api/metrics/slow-endpoints?serviceId=" + serviceId + "&hours=24&thresholdMs=500").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.thresholdMs").value(500))
                .andExpect(jsonPath("$.endpoints[0].endpoint").value("/api/payments"));

        mockMvc.perform(get("/api/metrics/timeseries?serviceId=" + serviceId + "&hours=6").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bucket").value("30m"))
                .andExpect(jsonPath("$.points.length()").value(13));

        mockMvc.perform(get("/api/metrics/summary?hours=0").header("Authorization", "Bearer " + token))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/metrics").header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"serviceId\":" + serviceId + ",\"endpoint\":\"\",\"statusCode\":99,\"responseTimeMs\":-5}"))
                .andExpect(status().isBadRequest());

        // Error rate alert fired once, not once per request.
        MvcResult alerts = mockMvc.perform(get("/api/alerts?status=OPEN").header("Authorization", "Bearer " + token)).andExpect(status().isOk()).andReturn();
        JsonNode alertContent = objectMapper.readTree(alerts.getResponse().getContentAsString()).get("content");
        assertEquals(1, alertContent.size());
        assertEquals("ERROR_RATE", alertContent.get(0).get("ruleType").asText());
        assertEquals("payments-api", alertContent.get(0).get("serviceName").asText());

        // Errors group by fingerprint.
        String errorBody = "{\"serviceId\":" + serviceId + ",\"exceptionType\":\"java.lang.IllegalStateException\",\"message\":\"Order 1001 failed\",\"stackTrace\":\"java.lang.IllegalStateException: Order 1001 failed\\n\\tat com.example.Checkout.run(Checkout.java:42)\"}";
        MvcResult firstError = mockMvc.perform(post("/api/errors").header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON).content(errorBody))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.occurrenceCount").value(1))
                .andReturn();
        long errorId = objectMapper.readTree(firstError.getResponse().getContentAsString()).get("id").asLong();

        String errorBody2 = "{\"serviceId\":" + serviceId + ",\"exceptionType\":\"java.lang.IllegalStateException\",\"message\":\"Order 2048 failed\"}";
        mockMvc.perform(post("/api/errors").header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON).content(errorBody2))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(errorId))
                .andExpect(jsonPath("$.occurrenceCount").value(2));

        mockMvc.perform(get("/api/errors?serviceId=" + serviceId + "&minOccurrences=2&q=Order&sort=occurrenceCount&direction=desc")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].stackTraceSnippet").value(org.hamcrest.Matchers.containsString("Checkout.java:42")));

        mockMvc.perform(post("/api/errors").header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"serviceId\":9999,\"exceptionType\":\"X\",\"message\":\"Y\"}"))
                .andExpect(status().isNotFound());

        // Logs: ingest, filter, paginate, sort.
        for (int i = 0; i < 5; i++) {
            String level = i < 2 ? "ERROR" : "INFO";
            mockMvc.perform(post("/api/logs").header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"serviceId\":" + serviceId + ",\"level\":\"" + level + "\",\"loggerName\":\"c.example.PaymentService\",\"message\":\"Payment step " + i + (i < 2 ? " failed with timeout" : " completed") + "\"}"))
                    .andExpect(status().isCreated());
        }
        mockMvc.perform(get("/api/logs?serviceId=" + serviceId + "&level=ERROR&q=failed&page=0&size=1&sort=loggedAt&direction=desc")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.content[0].level").value("ERROR"));
        mockMvc.perform(get("/api/logs?page=0&size=2").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(5))
                .andExpect(jsonPath("$.content.length()").value(2));
        mockMvc.perform(get("/api/logs?sort=message").header("Authorization", "Bearer " + token))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/logs?level=LOUD").header("Authorization", "Bearer " + token))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/logs").header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"serviceId\":" + serviceId + ",\"level\":\"INFO\",\"message\":\"  \"}"))
                .andExpect(status().isBadRequest());
    }

    // ---------- analytics and service management ----------

    @Test
    void analyticsSummaryUptimeAndServiceLifecycleWork() throws Exception {
        String token = admin();
        long aId = createService(token, "alpha-api", localUrl(), "/api/demo/ok", 500);
        long bId = createService(token, "beta-api", localUrl(), "/api/demo/fail", 500);
        createService(token, "gamma-api", localUrl(), "/api/demo/ok", 500);

        mockMvc.perform(post("/api/alert-rules").header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Service down\",\"ruleType\":\"SERVICE_DOWN\",\"thresholdValue\":1,\"windowMinutes\":5,\"severity\":\"CRITICAL\",\"enabled\":true}"))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/services/" + aId + "/check").header("Authorization", "Bearer " + token)).andExpect(status().isOk());
        mockMvc.perform(post("/api/services/" + bId + "/check").header("Authorization", "Bearer " + token)).andExpect(status().isOk());
        mockMvc.perform(post("/api/services/" + bId + "/check").header("Authorization", "Bearer " + token)).andExpect(status().isOk());

        mockMvc.perform(get("/api/analytics/summary?hours=24").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalServices").value(3))
                .andExpect(jsonPath("$.servicesDown").value(1))
                .andExpect(jsonPath("$.servicesUp").value(1))
                .andExpect(jsonPath("$.openAlerts").value(1))
                .andExpect(jsonPath("$.uptimePercent").value(33.33));

        mockMvc.perform(get("/api/analytics/uptime?days=7").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.days").value(7))
                .andExpect(jsonPath("$.services.length()").value(3))
                .andExpect(jsonPath("$.services[0].days.length()").value(7))
                .andExpect(jsonPath("$.services[0].days[6].totalChecks").isNumber());

        mockMvc.perform(get("/api/analytics/requests?hours=6").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.points.length()").value(7));
        mockMvc.perform(get("/api/analytics/uptime?days=0").header("Authorization", "Bearer " + token)).andExpect(status().isBadRequest());

        // Pagination and search on the service list.
        mockMvc.perform(get("/api/services?q=api&page=0&size=2&sort=name&direction=desc").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.content[0].name").value("gamma-api"))
                .andExpect(jsonPath("$.first").value(true))
                .andExpect(jsonPath("$.last").value(false));

        // Update then delete.
        mockMvc.perform(put("/api/services/" + aId).header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"alpha-api\",\"baseUrl\":\"http://127.0.0.1:" + port + "\",\"healthPath\":\"/api/demo/ok\",\"checkIntervalSeconds\":30,\"slowThresholdMs\":250,\"expectedStatus\":200,\"enabled\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.checkIntervalSeconds").value(30))
                .andExpect(jsonPath("$.enabled").value(false));
        mockMvc.perform(delete("/api/services/" + aId).header("Authorization", "Bearer " + token)).andExpect(status().isNoContent());
        mockMvc.perform(get("/api/services/" + aId).header("Authorization", "Bearer " + token)).andExpect(status().isNotFound());

        // Alert rules: list, conflict, delete.
        MvcResult rules = mockMvc.perform(get("/api/alert-rules").header("Authorization", "Bearer " + token)).andExpect(status().isOk()).andReturn();
        JsonNode ruleList = objectMapper.readTree(rules.getResponse().getContentAsString());
        assertEquals(1, ruleList.size(), "one rule was created in this test");
        long ruleId = ruleList.get(0).get("id").asLong();
        mockMvc.perform(delete("/api/alert-rules/" + ruleId).header("Authorization", "Bearer " + token)).andExpect(status().isNoContent());
        mockMvc.perform(post("/api/alert-rules").header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Bad rule\",\"ruleType\":\"LATENCY\",\"thresholdValue\":-1}"))
                .andExpect(status().isBadRequest());
    }
}
