package com.sao.dto;

import java.math.BigDecimal;
import java.util.List;

public record ResumenVentasDto(List<FilaResumen> locales, List<FilaMedio> medios) {

    public record FilaResumen(String local, BigDecimal ventaConDescuentos, BigDecimal descuentos,
                              BigDecimal impuestos, BigDecimal propinas, long personas, long ordenes,
                              BigDecimal ventaNoFiscal, BigDecimal impuestosNoFiscal) {}

    public record FilaMedio(String local, String medio, boolean fiscalizado,
                            BigDecimal monto, long transacciones) {}
}