package com.example.lambda.store;

import com.example.lambda.model.CompraEvento;

public interface CompraStore {

    /**
     * Guarda la compra procesada. Devuelve false si ya existia (mensaje duplicado:
     * SQS estandar garantiza entrega "al menos una vez", por eso el procesamiento es idempotente).
     */
    boolean guardar(CompraEvento evento, String estado, long puntos, String messageId);
}
