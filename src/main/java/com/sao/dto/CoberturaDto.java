package com.sao.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * Qué locales tienen huecos de datos en un rango.
 * faltantes = rangos de días sin ninguna venta cargada (pueden ser cierres reales o fallas de sincronización).
 * sinDatos = el local no tiene ni una venta en todo el rango (o está mal configurado).
 */
public record CoberturaDto(List<FilaCobertura> locales, boolean hayProblemas) {

    public record FilaCobertura(String local, boolean sinDatos, String motivo,
                                List<Rango> faltantes, LocalDate ultimaSync) {}

    public record Rango(LocalDate desde, LocalDate hasta, int dias) {}
}