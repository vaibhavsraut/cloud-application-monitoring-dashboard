package com.vaibhav.monitoring.unit;

import com.vaibhav.monitoring.config.JwtProperties;
import com.vaibhav.monitoring.security.JwtService;
import io.jsonwebtoken.Claims;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class JwtServiceTest {

    private JwtService service(String secret) {
        JwtProperties properties = new JwtProperties();
        properties.setSecret(secret);
        properties.setExpirationMinutes(10);
        return new JwtService(properties);
    }

    @Test
    void generatedTokenContainsSubjectAndRole() {
        JwtService jwt = service("unit-test-secret-key-that-is-long-enough-123456");
        String token = jwt.generateToken("admin", "ADMIN");
        Claims claims = jwt.parse(token);
        assertNotNull(claims);
        assertEquals("admin", claims.getSubject());
        assertEquals("ADMIN", claims.get("role", String.class));
        assertEquals(600, jwt.getExpirationSeconds());
    }

    @Test
    void tamperedOrGarbageTokenReturnsNull() {
        JwtService jwt = service("unit-test-secret-key-that-is-long-enough-123456");
        assertNull(jwt.parse("not-a-jwt"));
        assertNull(jwt.parse(null));
        assertNull(jwt.parse(""));
        String token = jwt.generateToken("admin", "ADMIN");
        assertNull(jwt.parse(token + "x"));
    }

    @Test
    void tokenSignedWithAnotherKeyIsRejected() {
        JwtService issuer = service("unit-test-secret-key-that-is-long-enough-123456");
        JwtService other = service("another-secret-key-that-is-also-long-enough-9876");
        assertNull(other.parse(issuer.generateToken("admin", "ADMIN")));
    }

    @Test
    void shortSecretIsRejected() {
        assertThrows(IllegalStateException.class, () -> service("too-short"));
    }
}
