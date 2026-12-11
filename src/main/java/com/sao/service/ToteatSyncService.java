package com.sao.service;

import com.sao.config.ToteatProperties;
import com.sao.dto.ToteatPagoDto;
import com.sao.model.SyncEstado;
import com.sao.repository.ISyncEstadoRepository;
import com.sao.service.ToteatApiClientService.ToteatApiException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Logger;

@Service
public class ToteatSyncService {

    private static final Logger LOG = Logger.getLogger(ToteatSyncService.class.getName());

    private final ToteatProperties props;
    private final ToteatApiClientService client;
    private final OrdenImportService importService;
    private final ISyncEstadoRepository syncRepo;

    private final AtomicBoolean enCurso = new AtomicBoolean(false);
    private volatile Instant ultimoManual = Instant.EPOCH;

    public ToteatSyncService(ToteatProperties props, ToteatApiClientService client,
                             OrdenImportService importService, ISyncEstadoRepository syncRepo) {
        this.props = props;
        this.client = client;
        this.importService = importService;
        this.syncRepo = syncRepo;
    }

    // ---------- Ciclo automático ----------
    @Scheduled(initialDelayString = "${toteat.api.inicio-ms:10000}",
            fixedDelayString = "${toteat.api.ciclo-ms:1800000}")
    public void sincronizar() {
        if (!props.isHabilitado()) return;
        if (!enCurso.compareAndSet(false, true)) return;
        try {
            ejecutarCiclo();
        } finally {
            enCurso.set(false);
        }
    }

    // ---------- Botón "Actualizar datos" ----------
    public String iniciarManual() {
        if (!props.isHabilitado()) return "La sincronización está deshabilitada.";
        if (Duration.between(ultimoManual, Instant.now()).toSeconds() < 120)
            return "Se actualizó hace instantes. Probá en un par de minutos.";
        if (!enCurso.compareAndSet(false, true)) return "Ya hay una sincronización en curso.";
        ultimoManual = Instant.now();
        new Thread(() -> {
            try {
                ejecutarCiclo();
            } finally {
                enCurso.set(false);
            }
        }, "sync-manual").start();
        return null;
    }

    public boolean estaEnCurso() {
        return enCurso.get();
    }

    private void ejecutarCiclo() {
        List<ToteatProperties.Local> locales = props.getLocales();
        if (locales.isEmpty()) return;

        LocalDate hoy = LocalDate.now(ZoneId.of(props.getZona()));
        // Máx. 8 hilos: el pool de Hikari por defecto es de 10 conexiones
        int hilos = Math.min(8, Math.max(1, props.getHilos()));
        LOG.info("[Toteat] Iniciando ciclo con " + locales.size() + " locales y " + hilos + " hilo(s)");

        ExecutorService pool = Executors.newFixedThreadPool(hilos);
        AtomicInteger nuevas = new AtomicInteger();
        List<Future<?>> tareas = new ArrayList<>();

        for (ToteatProperties.Local local : locales) {
            if (!local.estaCompleto()) {
                LOG.warning("[Toteat] Local '" + local.getNombre() + "' incompleto: se omite.");
                continue;
            }
            tareas.add(pool.submit(() -> {
                try {
                    nuevas.addAndGet(sincronizarLocal(local, hoy));
                } catch (ToteatApiException e) {
                    LOG.severe("[Toteat] " + e.getMessage());
                } catch (Exception e) {
                    LOG.severe("[Toteat] Error inesperado en '" + local.getNombre() + "': " + e.getClass().getSimpleName());
                }
            }));
        }
        pool.shutdown();
        for (Future<?> f : tareas) {
            try {
                f.get();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                pool.shutdownNow();
                break;
            } catch (Exception ignored) { }
        }
        LOG.info("[Toteat] Ciclo terminado. Pagos nuevos guardados en total: " + nuevas.get());
    }

    private int sincronizarLocal(ToteatProperties.Local local, LocalDate hoy) {
        SyncEstado estado = syncRepo.findByLocalNombreIgnoreCase(local.getNombre()).orElseGet(() -> {
            SyncEstado s = new SyncEstado();
            s.setLocalNombre(local.getNombre());
            s.setUltimaFechaSincronizada(local.getCargarDesde() != null ? local.getCargarDesde() : props.getCargarDesde());
            return s;
        });

        LocalDate desde = estado.getUltimaFechaSincronizada() != null
                ? estado.getUltimaFechaSincronizada() : hoy.minusDays(props.getDiasAtras());
        int nuevas = 0;

        for (LocalDate dia = desde; !dia.isAfter(hoy); dia = dia.plusDays(1)) {
            int intentos = 0;
            boolean reintentoIntegridad = false;
            while (true) {
                try {
                    List<ToteatPagoDto> pagos = client.ventas(local, dia, dia);
                    nuevas += importService.importar(local.getNombre(), pagos, dia);
                    estado.setUltimaFechaSincronizada(dia);
                    syncRepo.save(estado);
                    LOG.info("[Toteat] " + local.getNombre() + " " + dia + ": " + pagos.size()
                            + " pagos recibidos, " + nuevas + " nuevos en este local");
                    break;
                } catch (ToteatApiException e) {
                    if (e.esLimite() && ++intentos <= 2) {
                        LOG.warning("[Toteat] Límite en " + local.getNombre() + ", espero 65 s y reintento.");
                        try {
                            Thread.sleep(65_000);
                        } catch (InterruptedException ie) {
                            Thread.currentThread().interrupt();
                            return nuevas;
                        }
                        continue;
                    }
                    LOG.warning("[Toteat] " + local.getNombre() + " " + dia + ": " + e.getMessage());
                    return nuevas; // sigo en el próximo ciclo desde ultimaFechaSincronizada
                } catch (DataIntegrityViolationException e) {
                    // Típico en paralelo: dos locales crean el mismo producto (sku único) a la vez.
                    if (!reintentoIntegridad) {
                        reintentoIntegridad = true;
                        LOG.warning("[Toteat] Colisión de datos en " + local.getNombre() + " " + dia + ", reintento.");
                        continue;
                    }
                    LOG.severe("[Toteat] " + local.getNombre() + " " + dia + " falló por datos inválidos, "
                            + "se omite el día (la revisión nocturna lo reintenta): " + causaCorta(e));
                    break;
                } catch (RuntimeException e) {
                    // Una orden rara no debe trabar el local para siempre
                    LOG.severe("[Toteat] " + local.getNombre() + " " + dia + " error: " + causaCorta(e));
                    break;
                }
            }
        }
        return nuevas;
    }

    private static String causaCorta(Throwable e) {
        Throwable t = e;
        while (t.getCause() != null) t = t.getCause();
        String m = String.valueOf(t.getMessage());
        return m.length() > 300 ? m.substring(0, 300) : m;
    }

    // ---------- Revisión nocturna ----------
    @Scheduled(cron = "${toteat.api.cron-revision:0 30 4 * * *}", zone = "America/Argentina/Buenos_Aires")
    public void revisarUltimosDias() {
        if (!props.isHabilitado() || !enCurso.compareAndSet(false, true)) return;
        try {
            LocalDate hoy = LocalDate.now(ZoneId.of(props.getZona()));
            for (ToteatProperties.Local local : props.getLocales()) {
                if (!local.estaCompleto()) continue;
                for (int i = 7; i >= 1; i--) {
                    LocalDate dia = hoy.minusDays(i);
                    try {
                        importService.importar(local.getNombre(), client.ventas(local, dia, dia), dia);
                    } catch (Exception e) {
                        LOG.warning("[Toteat] Revisión " + local.getNombre() + " " + dia + ": " + causaCorta(e));
                    }
                }
            }
            LOG.info("[Toteat] Revisión nocturna terminada.");
        } finally {
            enCurso.set(false);
        }
    }
}