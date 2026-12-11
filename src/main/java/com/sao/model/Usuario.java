package com.sao.model;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import java.util.List;

@Entity
@Table(name = "usuarios")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class Usuario {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String username; // Nombre descriptivo (ej: Belén, Pepe)

    @Column(unique = true, nullable = false)
    private String email;

    private String password; // Puede ser null mientras espera que el usuario acepte la invitación

    @Column(nullable = false)
    private boolean esAdmin;

    private boolean activo = false;

    private String tokenInvitacion;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "usuario_locales", joinColumns = @JoinColumn(name = "usuario_id"))
    @Column(name = "local_nombre")
    private List<String> localesPermitidos;
}