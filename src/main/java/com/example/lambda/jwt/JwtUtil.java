package com.example.lambda.jwt;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Firma y verificacion de JWT HS256 sin librerias externas (solo javax.crypto),
 * compatible con los tokens que emite ms-usuarios.
 */
public final class JwtUtil {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final Base64.Encoder B64 = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder B64D = Base64.getUrlDecoder();

    private JwtUtil() {}

    /** Token de servicio (rol SERVICE) que usa la Lambda para llamar a ms-compras. */
    public static String tokenServicio(String secret, String subject, long segundos) {
        long ahora = Instant.now().getEpochSecond();
        Map<String, Object> claims = new LinkedHashMap<>();
        claims.put("iss", "lambda-procesar-compras");
        claims.put("sub", subject);
        claims.put("roles", List.of("SERVICE"));
        claims.put("iat", ahora);
        claims.put("exp", ahora + segundos);
        return firmar(claims, secret);
    }

    public static String firmar(Map<String, Object> claims, String secret) {
        try {
            String header = B64.encodeToString("{\"alg\":\"HS256\",\"typ\":\"JWT\"}".getBytes(StandardCharsets.UTF_8));
            String payload = B64.encodeToString(MAPPER.writeValueAsBytes(claims));
            String firma = B64.encodeToString(hmac(header + "." + payload, secret));
            return header + "." + payload + "." + firma;
        } catch (Exception e) {
            throw new IllegalStateException("No se pudo firmar el JWT", e);
        }
    }

    /**
     * Verifica firma HS256 y expiracion. Devuelve los claims si es valido.
     * @throws JwtInvalidoException si el token no es valido
     */
    public static Map<String, Object> verificar(String token, String secret) {
        if (token == null || token.isBlank()) {
            throw new JwtInvalidoException("token ausente");
        }
        String[] partes = token.trim().split("\\.");
        if (partes.length != 3) {
            throw new JwtInvalidoException("formato invalido");
        }
        try {
            Map<String, Object> header = MAPPER.readValue(B64D.decode(partes[0]), new TypeReference<>() {});
            if (!"HS256".equals(header.get("alg"))) {
                throw new JwtInvalidoException("algoritmo no permitido: " + header.get("alg"));
            }
            byte[] esperada = hmac(partes[0] + "." + partes[1], secret);
            byte[] recibida = B64D.decode(partes[2]);
            if (!MessageDigest.isEqual(esperada, recibida)) {      // comparacion en tiempo constante
                throw new JwtInvalidoException("firma invalida");
            }
            Map<String, Object> claims = MAPPER.readValue(B64D.decode(partes[1]), new TypeReference<>() {});
            Object exp = claims.get("exp");
            if (!(exp instanceof Number n) || n.longValue() < Instant.now().getEpochSecond()) {
                throw new JwtInvalidoException("token expirado");
            }
            return claims;
        } catch (JwtInvalidoException e) {
            throw e;
        } catch (Exception e) {
            throw new JwtInvalidoException("token ilegible: " + e.getMessage());
        }
    }

    private static byte[] hmac(String data, String secret) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
    }

    public static class JwtInvalidoException extends RuntimeException {
        public JwtInvalidoException(String mensaje) {
            super(mensaje);
        }
    }
}
