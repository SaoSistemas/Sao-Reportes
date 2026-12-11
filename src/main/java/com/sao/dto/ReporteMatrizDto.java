package com.sao.dto;

import java.math.BigDecimal;

public class ReporteMatrizDto {
    private String localNombre;
    private Integer periodo;
    private BigDecimal valor;
    private Long conteoOrdenes;

    // Constructor para sumas y promedios (BigDecimal)
    public ReporteMatrizDto(String localNombre, Integer periodo, BigDecimal valor) {
        this.localNombre = localNombre;
        this.periodo = periodo;
        this.valor = valor != null ? valor : BigDecimal.ZERO;
    }

    // Constructor para conteos exactos (Long)
    public ReporteMatrizDto(String localNombre, Integer periodo, Long conteoOrdenes) {
        this.localNombre = localNombre;
        this.periodo = periodo;
        this.conteoOrdenes = conteoOrdenes != null ? conteoOrdenes : 0L;
        this.valor = BigDecimal.valueOf(this.conteoOrdenes);
    }

    // Getters y Setters
    public String getLocalNombre() { return localNombre; }
    public void setLocalNombre(String localNombre) { this.localNombre = localNombre; }

    public Integer getPeriodo() { return periodo; }
    public void setPeriodo(Integer periodo) { this.periodo = periodo; }

    public BigDecimal getValor() { return valor; }
    public void setValor(BigDecimal valor) { this.valor = valor; }

    public Long getConteoOrdenes() { return conteoOrdenes; }
    public void setConteoOrdenes(Long conteoOrdenes) { this.conteoOrdenes = conteoOrdenes; }
}