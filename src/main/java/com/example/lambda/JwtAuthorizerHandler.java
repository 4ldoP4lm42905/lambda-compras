package com.example.lambda;

import com.amazonaws.services.lambda.runtime.Context;
import com.amazonaws.services.lambda.runtime.RequestHandler;
import com.example.lambda.jwt.JwtUtil;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Lambda Authorizer para AWS API Gateway (HTTP API, payload 2.0, "simple responses").
 * Valida el JWT de la cabecera Authorization antes de que la peticion llegue a EC2.
 *
 * Respuesta: { "isAuthorized": true|false, "context": { "sub": ..., "roles": ... } }
 * Handler: com.example.lambda.JwtAuthorizerHandler::handleRequest
 */
public class JwtAuthorizerHandler implements RequestHandler<Map<String, Object>, Map<String, Object>> {

    private final String secret;

    public JwtAuthorizerHandler() {
        this(System.getenv("JWT_SECRET"));
    }

    public JwtAuthorizerHandler(String secret) {
        this.secret = secret;
    }

    @Override
    @SuppressWarnings("unchecked")
    public Map<String, Object> handleRequest(Map<String, Object> event, Context context) {
        Map<String, Object> respuesta = new HashMap<>();
        String header = null;

        Object headers = event.get("headers");
        if (headers instanceof Map<?, ?> h) {
            Object valor = ((Map<String, Object>) h).get("authorization");
            if (valor == null) {
                valor = ((Map<String, Object>) h).get("Authorization");
            }
            header = valor == null ? null : valor.toString();
        }
        if (header == null && event.get("identitySource") instanceof List<?> fuentes && !fuentes.isEmpty()) {
            header = String.valueOf(fuentes.get(0));
        }

        try {
            if (header == null || !header.startsWith("Bearer ")) {
                throw new JwtUtil.JwtInvalidoException("falta cabecera Authorization: Bearer <token>");
            }
            Map<String, Object> claims = JwtUtil.verificar(header.substring(7), secret);
            Map<String, Object> ctx = new HashMap<>();
            ctx.put("sub", String.valueOf(claims.get("sub")));
            ctx.put("roles", String.valueOf(claims.get("roles")));
            respuesta.put("isAuthorized", true);
            respuesta.put("context", ctx);
            log(context, "Autorizado: " + claims.get("sub"));
        } catch (JwtUtil.JwtInvalidoException e) {
            respuesta.put("isAuthorized", false);
            log(context, "Denegado: " + e.getMessage());
        }
        return respuesta;
    }

    private static void log(Context context, String mensaje) {
        if (context != null && context.getLogger() != null) {
            context.getLogger().log(mensaje + "\n");
        }
    }
}
