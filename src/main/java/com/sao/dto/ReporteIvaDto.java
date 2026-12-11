package com.sao.dto;

import java.math.BigDecimal;
import java.util.List;

public record ReporteIvaDto(List<FilaIva> locales, List<String> avisos) {

    /**
     * bruto = venta con IVA, neto = sin IVA, iva = IVA real informado por Toteat.
     * brutoNoFiscal / ivaNoFiscal = parte cobrada en medios no fiscalizados (ej. "Efectivo Efectivo").
     */
    public record FilaIva(String local,
                          BigDecimal bruto105, BigDecimal neto105, BigDecimal iva105,
                          BigDecimal bruto21, BigDecimal neto21, BigDecimal iva21,
                          BigDecimal brutoSinIva, BigDecimal brutoOtras, BigDecimal ivaOtras,
                          BigDecimal ivaTotal, BigDecimal brutoNoFiscal, BigDecimal ivaNoFiscal) {}
}
