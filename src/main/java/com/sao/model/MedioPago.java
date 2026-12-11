package com.sao.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Catálogo de medios de pago y si están fiscalizados. Los medios nuevos se dan de alta solos al importar. */
@Entity
@Table(name = "medio_pago")
@Getter
@Setter
@NoArgsConstructor
public class MedioPago {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(unique = true, nullable = false)
    private String nombre;

    private boolean fiscalizado = true;

    public MedioPago(String nombre, boolean fiscalizado) {
        this.nombre = nombre;
        this.fiscalizado = fiscalizado;
    }
}
