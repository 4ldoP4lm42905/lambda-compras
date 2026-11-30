package com.example.lambda;

import com.amazonaws.services.lambda.runtime.events.SQSBatchResponse;
import com.amazonaws.services.lambda.runtime.events.SQSEvent;
import com.example.lambda.model.CompraEvento;
import org.junit.jupiter.api.Test;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class ProcesarCompraHandlerTest {

    /** DynamoDB en memoria */
    static class FakeStore implements com.example.lambda.store.CompraStore {
        final Map<Long, String> items = new HashMap<>();
        public boolean guardar(CompraEvento e, String estado, long puntos, String messageId) {
            return items.putIfAbsent(e.getIdCompra(), estado + ":" + puntos) == null;
        }
    }

    static class FakeCallback implements com.example.lambda.callback.ComprasCallback {
        final List<String> llamadas = new ArrayList<>();
        public void actualizarEstado(long idCompra, String estado) { llamadas.add(idCompra + "=" + estado); }
    }

    private static SQSEvent.SQSMessage msg(String id, String body) {
        SQSEvent.SQSMessage m = new SQSEvent.SQSMessage();
        m.setMessageId(id);
        m.setBody(body);
        return m;
    }

    private static SQSEvent evento(SQSEvent.SQSMessage... mensajes) {
        SQSEvent e = new SQSEvent();
        e.setRecords(List.of(mensajes));
        return e;
    }

    @Test
    void procesaCompraYCalculaPuntos() {
        FakeStore store = new FakeStore();
        FakeCallback cb = new FakeCallback();
        SQSBatchResponse r = new ProcesarCompraHandler(store, cb).handleRequest(evento(
                msg("m1", "{\"evento\":\"CompraCreada\",\"idCompra\":1,\"idUsuario\":2,\"emailUsuario\":\"a@a.cl\",\"idVideojuego\":3,\"montoTotal\":19990.0}")), null);

        assertTrue(r.getBatchItemFailures().isEmpty());
        assertEquals("PROCESADA:19", store.items.get(1L));
        assertEquals(List.of("1=PROCESADA"), cb.llamadas);
    }

    @Test
    void mensajeInvalidoSeReportaComoFallidoSinAfectarAlResto() {
        FakeStore store = new FakeStore();
        SQSBatchResponse r = new ProcesarCompraHandler(store, new FakeCallback()).handleRequest(evento(
                msg("ok", "{\"idCompra\":5,\"idUsuario\":2,\"idVideojuego\":3,\"montoTotal\":1000}"),
                msg("malo", "esto no es json")), null);

        assertEquals(1, r.getBatchItemFailures().size());
        assertEquals("malo", r.getBatchItemFailures().get(0).getItemIdentifier());
        assertTrue(store.items.containsKey(5L));
    }

    @Test
    void mensajeDuplicadoEsIdempotente() {
        FakeStore store = new FakeStore();
        FakeCallback cb = new FakeCallback();
        ProcesarCompraHandler h = new ProcesarCompraHandler(store, cb);
        String body = "{\"idCompra\":9,\"idUsuario\":2,\"idVideojuego\":3,\"montoTotal\":5000}";
        h.handleRequest(evento(msg("a", body)), null);
        h.handleRequest(evento(msg("b", body)), null);

        assertEquals(1, store.items.size());
        assertEquals(2, cb.llamadas.size());
    }

    @Test
    void montoInvalidoSeRechaza() {
        FakeStore store = new FakeStore();
        FakeCallback cb = new FakeCallback();
        new ProcesarCompraHandler(store, cb).handleRequest(evento(
                msg("x", "{\"idCompra\":4,\"idUsuario\":2,\"idVideojuego\":3,\"montoTotal\":0}")), null);
        assertEquals(List.of("4=RECHAZADA"), cb.llamadas);
    }
}
