package com.sao.service;

import com.sao.model.Orden;
import com.sao.model.Usuario;
import com.sao.repository.IUsuarioRepository;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

/**
 * Único lugar donde se decide qué órdenes puede ver cada usuario.
 * Regla: si no hay usuario válido, no se ve nada (nunca "ver todo por defecto").
 */
@Service
public class AccesoLocalesService {

    private final IUsuarioRepository usuarioRepository;

    public AccesoLocalesService(IUsuarioRepository usuarioRepository) {
        this.usuarioRepository = usuarioRepository;
    }

    // La identidad sale de la sesión, no de un encabezado que el cliente pueda inventar
    public Optional<Usuario> usuarioActual(Authentication auth) {
        if (auth == null || auth.getName() == null) return Optional.empty();
        return usuarioRepository.findByEmailIgnoreCase(auth.getName())
                .filter(Usuario::isActivo);
    }

    public boolean puedeVerLocal(Usuario usuario, String local) {
        if (usuario == null || local == null) return false;
        if (usuario.isEsAdmin()) return true;
        List<String> permitidos = usuario.getLocalesPermitidos();
        return permitidos != null && permitidos.stream().anyMatch(l -> l.equalsIgnoreCase(local));
    }

    public List<Orden> filtrarPermitidas(Usuario usuario, List<Orden> todas) {
        if (usuario == null) return List.of();
        if (usuario.isEsAdmin()) return todas;
        return todas.stream()
                .filter(o -> puedeVerLocal(usuario, o.getLocalNombre()))
                .toList();
    }
}