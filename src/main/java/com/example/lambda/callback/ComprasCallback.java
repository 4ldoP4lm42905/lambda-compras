package com.example.lambda.callback;

/** Notifica a ms-compras el resultado del procesamiento. */
public interface ComprasCallback {

    void actualizarEstado(long idCompra, String estado);
}
