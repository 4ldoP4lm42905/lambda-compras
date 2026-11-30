package com.example.lambda;

import com.example.lambda.jwt.JwtUtil;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class JwtUtilTest {

    private static final String SECRET = "test-secret-de-al-menos-32-caracteres-123456";

    @Test
    void firmaYVerificaToken() {
        String token = JwtUtil.tokenServicio(SECRET, "lambda", 60);
        Map<String, Object> claims = JwtUtil.verificar(token, SECRET);
        assertEquals("lambda", claims.get("sub"));
        assertEquals(List.of("SERVICE"), claims.get("roles"));
    }

    @Test
    void rechazaFirmaConOtroSecreto() {
        String token = JwtUtil.tokenServicio(SECRET, "lambda", 60);
        assertThrows(JwtUtil.JwtInvalidoException.class,
                () -> JwtUtil.verificar(token, "otro-secreto-de-al-menos-32-caracteres-xx"));
    }

    @Test
    void rechazaTokenExpirado() {
        long antes = Instant.now().getEpochSecond() - 120;
        String token = JwtUtil.firmar(Map.of("sub", "x", "exp", antes), SECRET);
        assertThrows(JwtUtil.JwtInvalidoException.class, () -> JwtUtil.verificar(token, SECRET));
    }

    @Test
    void rechazaBasura() {
        assertThrows(JwtUtil.JwtInvalidoException.class, () -> JwtUtil.verificar("abc", SECRET));
        assertThrows(JwtUtil.JwtInvalidoException.class, () -> JwtUtil.verificar(null, SECRET));
    }
}
