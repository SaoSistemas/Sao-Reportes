package com.sao.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;

/**
 * Un elemento de "data" en la respuesta de GET /sales de Toteat (un PAGO de una orden cerrada).
 * Los campos numéricos son Object a propósito: Toteat a veces manda números y a veces texto ("12254,").
 * Se convierten con Num.dec().
 *
 * Los últimos 9 campos se agregaron para poder clasificar el canal y cuadrar con Toteat:
 *  - tableId: número (10, -90001) o texto ("V-10"). Negativo = pedido de app (Rappi / PedidosYa).
 *  - tableName: SALON, TAKE, PERSONAL, Virtual (mostrador) o vacío (apps).
 *  - comment / discountComment: solo se usan para detectar apps; NO se guardan (traen nombres de clientes).
 *  - fiscalAmt / fiscalNetAmt / fiscalTaxAmt / fiscalId: lo que Toteat fiscalizó de verdad (null = no fiscal).
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ToteatPagoDto(
        Long paymentId, Long orderId, String dateOpen, String dateClosed, Integer numberClients,
        Object discounts, Object gratuity, Object taxes, Object payed,
        String fiscalType, String tableName,
        List<Producto> products, List<FormaPago> paymentForms,
        Object tableId, String zoneName, String waiterName, String comment, String discountComment,
        Object fiscalId, Object fiscalAmt, Object fiscalNetAmt, Object fiscalTaxAmt) {

    /** OJO: netPrice es el precio de UNA unidad; el total de la línea es "payed"; "taxes" es el IVA de toda la línea.
     *  lineReference != 0 significa que la línea es un modificador/acompañamiento de otra (Vaso Chico, Dulce x3...). */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Producto(Object id, String name, Object quantity, Object netPrice, Object taxes,
                           Object discounts, Object payed, String hierarchyName,
                           Object lineId, Object lineReference, String hierarchyId, Object unitCost) {}

    /** method: RAPPI, PEDIDOS_YA, CASH o UNKNOWN. El nombre puede ser genérico (ej. CREDIT_CARD para Rappi). */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record FormaPago(Object id, String name, String method, Object amount) {}
}
