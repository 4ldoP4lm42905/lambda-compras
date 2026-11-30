package com.example.lambda.callback;

import com.example.lambda.jwt.JwtUtil;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/**
 * Llama a PATCH {COMPRAS_API_URL}/api/compras/{id}/estado a traves del API Gateway,
 * autenticandose con un JWT de servicio (rol SERVICE) firmado con JWT_SECRET.
 * Si COMPRAS_API_URL no esta definida, el callback se omite.
 */
public class HttpComprasCallback implements ComprasCallback {

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final String baseUrl;
    private final String jwtSecret;

    public HttpComprasCallback(String baseUrl, String jwtSecret) {
        this.baseUrl = baseUrl == null ? "" : baseUrl.replaceAll("/+$", "");
        this.jwtSecret = jwtSecret;
    }

    public static HttpComprasCallback fromEnv() {
        return new HttpComprasCallback(System.getenv("COMPRAS_API_URL"), System.getenv("JWT_SECRET"));
    }

    public boolean habilitado() {
        return !baseUrl.isBlank() && jwtSecret != null && !jwtSecret.isBlank();
    }

    @Override
    public void actualizarEstado(long idCompra, String estado) {
        if (!habilitado()) {
            return;
        }
        String token = JwtUtil.tokenServicio(jwtSecret, "lambda-procesar-compras", 300);
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/api/compras/" + idCompra + "/estado"))
                .timeout(Duration.ofSeconds(10))
                .header("Authorization", "Bearer " + token)
                .header("Content-Type", "application/json")
                .method("PATCH", HttpRequest.BodyPublishers.ofString("{\"estado\":\"" + estado + "\"}"))
                .build();
        try {
            HttpResponse<String> resp = http.send(request, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() == 404 || resp.statusCode() == 409) {
                // 404: la compra no existe (ej. mensaje de prueba). 409: ya tiene un estado final.
                // En ambos casos reintentar no sirve de nada.
                System.out.println("Callback omitido para compra " + idCompra + ": HTTP " + resp.statusCode());
                return;
            }
            if (resp.statusCode() / 100 != 2) {
                throw new IllegalStateException("ms-compras respondio " + resp.statusCode() + ": " + resp.body());
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Callback interrumpido", e);
        } catch (java.io.IOException e) {
            throw new IllegalStateException("No se pudo contactar ms-compras: " + e.getMessage(), e);
        }
    }
}
