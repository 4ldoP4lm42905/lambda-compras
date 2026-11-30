package com.example.lambda;

import com.example.lambda.jwt.JwtUtil;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class JwtAuthorizerHandlerTest {

    private static final String SECRET = "test-secret-de-al-menos-32-caracteres-123456";
    private final JwtAuthorizerHandler handler = new JwtAuthorizerHandler(SECRET);

    @Test
    void autorizaTokenValido() {
        String token = JwtUtil.tokenServicio(SECRET, "ana@duoc.cl", 60);
        Map<String, Object> r = handler.handleRequest(Map.of("headers", Map.of("authorization", "Bearer " + token)), null);
        assertEquals(true, r.get("isAuthorized"));
    }

    @Test
    void rechazaSinCabecera() {
        Map<String, Object> r = handler.handleRequest(Map.of("headers", Map.of()), null);
        assertEquals(false, r.get("isAuthorized"));
    }

    @Test
    void rechazaTokenFalso() {
        Map<String, Object> r = handler.handleRequest(Map.of("headers", Map.of("authorization", "Bearer a.b.c")), null);
        assertEquals(false, r.get("isAuthorized"));
    }
}
