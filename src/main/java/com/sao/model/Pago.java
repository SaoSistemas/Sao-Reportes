package com.sao.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

/** Forma de pago usada en una orden (paymentForms de Toteat). */
@Entity
@Table(name = "pago")
@Getter
@Setter
@NoArgsConstructor
public class Pago {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "orden_id", nullable = false)
    private Orden orden;

    @Column(nullable = false)
    private String medioPago;

    @Column(nullable = false)
    private BigDecimal monto;   // tal como lo informa Toteat (incluye propina si la hubo)

    private boolean fiscalizado = true;
}
