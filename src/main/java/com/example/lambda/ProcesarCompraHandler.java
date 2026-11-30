package com.example.lambda;

import com.amazonaws.services.lambda.runtime.Context;
import com.amazonaws.services.lambda.runtime.RequestHandler;
import com.amazonaws.services.lambda.runtime.events.SQSBatchResponse;
import com.amazonaws.services.lambda.runtime.events.SQSEvent;
import com.example.lambda.callback.ComprasCallback;
import com.example.lambda.callback.HttpComprasCallback;
import com.example.lambda.model.CompraEvento;
import com.example.lambda.store.CompraStore;
import com.example.lambda.store.DynamoCompraStore;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.List;

/**
 * CONSUMIDOR de la cola SQS "compras-queue" (trigger: event source mapping).
 *
 * Por cada mensaje "CompraCreada":
 *   1. Valida el contenido y calcula los puntos de fidelizacion (1 punto por cada $1.000).
 *   2. Guarda el resultado en DynamoDB (idempotente: un mensaje duplicado no se procesa dos veces).
 *   3. Notifica a ms-compras (PATCH /api/compras/{id}/estado) -> la compra pasa a PROCESADA o RECHAZADA.
 *
 * Usa "partial batch response": si un mensaje falla solo ese vuelve a la cola, y tras 3 intentos
 * SQS lo mueve a la DLQ "compras-dlq".
 *
 * Handler: com.example.lambda.ProcesarCompraHandler::handleRequest
 */
public class ProcesarCompraHandler implements RequestHandler<SQSEvent, SQSBatchResponse> {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final CompraStore store;
    private final ComprasCallback callback;

    /** Constructor usado por el runtime de Lambda (se ejecuta una vez por contenedor: warm start). */
    public ProcesarCompraHandler() {
        this(DynamoCompraStore.fromEnv(), HttpComprasCallback.fromEnv());
    }

    public ProcesarCompraHandler(CompraStore store, ComprasCallback callback) {
        this.store = store;
        this.callback = callback;
    }

    @Override
    public SQSBatchResponse handleRequest(SQSEvent event, Context context) {
        List<SQSBatchResponse.BatchItemFailure> fallidos = new ArrayList<>();
        List<SQSEvent.SQSMessage> mensajes = event.getRecords() == null ? List.of() : event.getRecords();
        log(context, "Recibidos " + mensajes.size() + " mensajes de SQS");

        for (SQSEvent.SQSMessage msg : mensajes) {
            try {
                procesar(msg, context);
            } catch (Exception e) {
                log(context, "ERROR mensaje " + msg.getMessageId() + ": " + e.getMessage());
                fallidos.add(new SQSBatchResponse.BatchItemFailure(msg.getMessageId()));
            }
        }
        log(context, "Procesados OK: " + (mensajes.size() - fallidos.size()) + ", fallidos: " + fallidos.size());
        return new SQSBatchResponse(fallidos);
    }

    void procesar(SQSEvent.SQSMessage msg, Context context) throws Exception {
        CompraEvento evento = MAPPER.readValue(msg.getBody(), CompraEvento.class);
        if (evento.getIdCompra() == null || evento.getIdUsuario() == null || evento.getMontoTotal() == null) {
            throw new IllegalArgumentException("Mensaje incompleto: " + msg.getBody());
        }

        String estado = evento.getMontoTotal() > 0 ? "PROCESADA" : "RECHAZADA";
        long puntos = "PROCESADA".equals(estado) ? (long) Math.floor(evento.getMontoTotal() / 1000) : 0;

        boolean nuevo = store.guardar(evento, estado, puntos, msg.getMessageId());
        log(context, String.format("Compra %d de usuario %d (%s): %s, %d puntos%s",
                evento.getIdCompra(), evento.getIdUsuario(), evento.getEmailUsuario(), estado, puntos,
                nuevo ? "" : " [duplicado, ya estaba en DynamoDB]"));

        // Se notifica aunque sea duplicado: el intento anterior pudo fallar justo en el callback.
        callback.actualizarEstado(evento.getIdCompra(), estado);
    }

    private static void log(Context context, String mensaje) {
        if (context != null && context.getLogger() != null) {
            context.getLogger().log(mensaje + "\n");
        } else {
            System.out.println(mensaje);
        }
    }
}
