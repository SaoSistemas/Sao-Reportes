package com.sao.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import java.time.LocalDate;

@Entity
@Table(name = "sync_estado")
@Getter
@Setter
@NoArgsConstructor
public class SyncEstado {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(unique = true, nullable = false)
    private String localNombre;

    private LocalDate ultimaFechaSincronizada;
}