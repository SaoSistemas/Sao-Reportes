package com.sao.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;

/**
 * Respuesta completa de GET /sales.
 * OK:      { "data": [...], "ok": true }
 * Rechazo: { "msg": { "texto": "Not Authorized", "tipo": 7 }, "ok": false }
 * msg es Object porque no se sabe si siempre llega como objeto o como texto.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ToteatVentasRespuesta(List<ToteatPagoDto> data, Boolean ok, Object msg) {}
