package com.sao.controller;

import com.sao.service.ToteatSyncService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.util.Map;

@RestController
@RequestMapping("/api/sync")
public class SyncController {

    private final ToteatSyncService sync;

    public SyncController(ToteatSyncService sync) { this.sync = sync; }

    @PostMapping("/ahora")
    public ResponseEntity<Map<String, String>> ahora() {
        String motivo = sync.iniciarManual();
        return motivo == null
                ? ResponseEntity.accepted().body(Map.of("mensaje", "Sincronizando…"))
                : ResponseEntity.status(409).body(Map.of("mensaje", motivo));
    }

    @GetMapping("/estado")
    public Map<String, Boolean> estado() {
        return Map.of("enCurso", sync.estaEnCurso());
    }
}