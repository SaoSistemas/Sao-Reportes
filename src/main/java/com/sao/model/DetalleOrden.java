package com.sao.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

/** Una línea de producto vendido. subtotal = importe de la línea CON IVA y con descuento. */
@Entity
@Table(name = "detalle_orden")
@Getter
@Setter
@NoArgsConstructor
public class DetalleOrden {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "orden_id", nullable = false)
    private Orden orden;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "producto_id", nullable = false)
    private Producto producto;

    @Column(nullable = false)
    private Integer cantidad;

    @Column(nullable = false)
    private BigDecimal precioUnitario;

    @Column(nullable = false)
    private BigDecimal subtotal;

    private BigDecimal impuesto = BigDecimal.ZERO;    // IVA de la línea, tal cual lo calcula Toteat
    private BigDecimal descuento = BigDecimal.ZERO;   // descuento de la línea (positivo)

    /** Alícuota deducida del impuesto: 0, 10.50, 21.00, etc. */
    @Column(precision = 5, scale = 2)
    private BigDecimal alicuota;

    /** Categoría de Toteat (hierarchyName) al momento de la venta. */
    private String categoria;

    /** Id de jerarquía de Toteat (ej. AB.010, BA.025). Las que empiezan con BA. suelen ser modificadores. */
    private String jerarquiaId;

    /** true si la línea es un modificador/acompañamiento de otra (lineReference != 0 en Toteat). Boolean (no boolean) para que ddl-auto=update pueda agregar la columna con filas existentes. */
    private Boolean modificador = false;
}
