package com.sao.dto;

import java.math.BigDecimal;

/** Filas de los reportes de análisis. Cada fila es por local: el filtro de locales se aplica en pantalla. */
public final class ReportesAnalisisDto {

    private ReportesAnalisisDto() {}

    public record FilaDescuento(String local, String motivo, boolean consumoPersonal, long cantidad, BigDecimal monto) {}

    public record FilaCategoria(String local, String categoria, BigDecimal monto, long unidades) {}

    public record FilaHora(String local, int hora, BigDecimal venta, long tickets) {}
}