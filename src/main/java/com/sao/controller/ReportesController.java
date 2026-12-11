package com.sao.controller;

import com.sao.model.Usuario;
import com.sao.service.AccesoLocalesService;
import com.sao.service.AnalisisVentasService;
import com.sao.service.ReporteIvaService;
import com.sao.service.ResumenVentasService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.Map;

@RestController
@RequestMapping("/api/reportes")
public class ReportesController {

    private final ReporteIvaService ivaService;
    private final ResumenVentasService resumenService;
    private final AnalisisVentasService analisisService;
    private final AccesoLocalesService acceso;

    public ReportesController(ReporteIvaService ivaService, ResumenVentasService resumenService,
                              AnalisisVentasService analisisService, AccesoLocalesService acceso) {
        this.ivaService = ivaService;
        this.resumenService = resumenService;
        this.analisisService = analisisService;
        this.acceso = acceso;
    }

    @GetMapping("/iva")
    public ResponseEntity<?> iva(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
            Authentication auth) {
        Usuario u = acceso.usuarioActual(auth).orElse(null);
        if (u == null) return ResponseEntity.status(401).build();
        if (desde.isAfter(hasta)) return rangoInvalido();
        return ResponseEntity.ok(ivaService.calcular(u, desde, hasta));
    }

    @GetMapping("/resumen")
    public ResponseEntity<?> resumen(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
            Authentication auth) {
        Usuario u = acceso.usuarioActual(auth).orElse(null);
        if (u == null) return ResponseEntity.status(401).build();
        if (desde.isAfter(hasta)) return rangoInvalido();
        return ResponseEntity.ok(resumenService.calcular(u, desde, hasta));
    }

    @GetMapping("/descuentos")
    public ResponseEntity<?> descuentos(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
            Authentication auth) {
        Usuario u = acceso.usuarioActual(auth).orElse(null);
        if (u == null) return ResponseEntity.status(401).build();
        if (desde.isAfter(hasta)) return rangoInvalido();
        return ResponseEntity.ok(analisisService.descuentos(u, desde, hasta));
    }

    @GetMapping("/categorias")
    public ResponseEntity<?> categorias(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
            Authentication auth) {
        Usuario u = acceso.usuarioActual(auth).orElse(null);
        if (u == null) return ResponseEntity.status(401).build();
        if (desde.isAfter(hasta)) return rangoInvalido();
        return ResponseEntity.ok(analisisService.categorias(u, desde, hasta));
    }

    @GetMapping("/horas")
    public ResponseEntity<?> horas(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
            Authentication auth) {
        Usuario u = acceso.usuarioActual(auth).orElse(null);
        if (u == null) return ResponseEntity.status(401).build();
        if (desde.isAfter(hasta)) return rangoInvalido();
        return ResponseEntity.ok(analisisService.horas(u, desde, hasta));
    }

    // --- NUEVOS ENDPOINTS DE ANÁLISIS ---

    @GetMapping("/top-productos")
    public ResponseEntity<?> topProductos(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
            Authentication auth) {
        Usuario u = acceso.usuarioActual(auth).orElse(null);
        if (u == null) return ResponseEntity.status(401).build();
        if (desde.isAfter(hasta)) return rangoInvalido();
        return ResponseEntity.ok(analisisService.topProductos(u, desde, hasta));
    }

    @GetMapping("/canales")
    public ResponseEntity<?> canales(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
            Authentication auth) {
        Usuario u = acceso.usuarioActual(auth).orElse(null);
        if (u == null) return ResponseEntity.status(401).build();
        if (desde.isAfter(hasta)) return rangoInvalido();
        return ResponseEntity.ok(analisisService.canales(u, desde, hasta));
    }

    @GetMapping("/notas-credito")
    public ResponseEntity<?> notasCredito(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
            Authentication auth) {
        Usuario u = acceso.usuarioActual(auth).orElse(null);
        if (u == null) return ResponseEntity.status(401).build();
        if (desde.isAfter(hasta)) return rangoInvalido();
        return ResponseEntity.ok(analisisService.notasCredito(u, desde, hasta));
    }

    @GetMapping("/consumo-personal")
    public ResponseEntity<?> consumoPersonal(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
            Authentication auth) {
        Usuario u = acceso.usuarioActual(auth).orElse(null);
        if (u == null) return ResponseEntity.status(401).build();
        if (desde.isAfter(hasta)) return rangoInvalido();
        return ResponseEntity.ok(analisisService.consumoPersonal(u, desde, hasta));
    }

    @GetMapping("/unidades-negocio")
    public ResponseEntity<?> unidadesNegocio(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
            Authentication auth) {
        Usuario u = acceso.usuarioActual(auth).orElse(null);
        if (u == null) return ResponseEntity.status(401).build();
        if (desde.isAfter(hasta)) return rangoInvalido();
        return ResponseEntity.ok(analisisService.unidadesNegocio(u, desde, hasta));
    }

    private ResponseEntity<?> rangoInvalido() {
        return ResponseEntity.badRequest().body(Map.of("error", "La fecha de inicio no puede ser posterior a la final."));
    }
}