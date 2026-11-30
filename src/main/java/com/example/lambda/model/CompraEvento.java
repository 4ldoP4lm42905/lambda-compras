package com.example.lambda.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** Mensaje publicado por ms-compras en la cola SQS "compras-queue". */
@JsonIgnoreProperties(ignoreUnknown = true)
public class CompraEvento {

    private String evento;
    private Long idCompra;
    private Long idUsuario;
    private String emailUsuario;
    private Long idVideojuego;
    private Double montoTotal;
    private String fechaCompra;

    public String getEvento() { return evento; }
    public void setEvento(String evento) { this.evento = evento; }
    public Long getIdCompra() { return idCompra; }
    public void setIdCompra(Long idCompra) { this.idCompra = idCompra; }
    public Long getIdUsuario() { return idUsuario; }
    public void setIdUsuario(Long idUsuario) { this.idUsuario = idUsuario; }
    public String getEmailUsuario() { return emailUsuario; }
    public void setEmailUsuario(String emailUsuario) { this.emailUsuario = emailUsuario; }
    public Long getIdVideojuego() { return idVideojuego; }
    public void setIdVideojuego(Long idVideojuego) { this.idVideojuego = idVideojuego; }
    public Double getMontoTotal() { return montoTotal; }
    public void setMontoTotal(Double montoTotal) { this.montoTotal = montoTotal; }
    public String getFechaCompra() { return fechaCompra; }
    public void setFechaCompra(String fechaCompra) { this.fechaCompra = fechaCompra; }
}
