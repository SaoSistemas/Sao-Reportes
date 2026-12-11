package com.sao.controller;

import com.sao.model.Orden;
import com.sao.model.Usuario;
import com.sao.service.AccesoLocalesService;
import com.sao.service.OrdenService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.List;

@RestController
@RequestMapping("/api/ordenes")
public class OrdenController {

    private final OrdenService ordenService;
    private final AccesoLocalesService acceso;

    public OrdenController(OrdenService ordenService, AccesoLocalesService acceso) {
        this.ordenService = ordenService;
        this.acceso = acceso;
    }

    @GetMapping
    public ResponseEntity<List<Orden>> listarOrdenes(Authentication auth) {
        Usuario usuario = acceso.usuarioActual(auth).orElse(null);
        if (usuario == null) return ResponseEntity.status(401).build();

        return ResponseEntity.ok(
                acceso.filtrarPermitidas(usuario, ordenService.obtenerTodasLasOrdenes()));
    }

    @GetMapping("/total-local")
    public ResponseEntity<BigDecimal> obtenerTotalPorLocal(@RequestParam String nombre, Authentication auth) {
        Usuario usuario = acceso.usuarioActual(auth).orElse(null);
        if (usuario == null) return ResponseEntity.status(401).build();
        if (!acceso.puedeVerLocal(usuario, nombre)) return ResponseEntity.status(403).build();

        return ResponseEntity.ok(ordenService.obtenerFacturacionTotalPorLocal(nombre));
    }
}