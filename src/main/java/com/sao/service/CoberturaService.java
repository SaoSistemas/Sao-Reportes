package com.sao.service;

import com.sao.config.ToteatProperties;
import com.sao.dto.CoberturaDto;
import com.sao.dto.CoberturaDto.FilaCobertura;
import com.sao.dto.CoberturaDto.Rango;
import com.sao.model.SyncEstado;
import com.sao.model.Usuario;
import com.sao.repository.IOrdenRepository;
import com.sao.repository.ISyncEstadoRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;

/**
 * Detecta días sin datos por local dentro de un rango, para avisar en pantalla
 * ("de este local no tenemos datos de tal día") y evitar diferencias inexplicables contra Toteat.
 * Solo mira hasta AYER: el día en curso todavía se está cargando.
 */
@Service
public class CoberturaService {

    private static final int MAX_DIAS = 400;

    private final ToteatProperties props;
    private final IOrdenRepository ordenRepo;
    private final ISyncEstadoRepository syncRepo;
    private final AccesoLocalesService acceso;

    public CoberturaService(ToteatProperties props, IOrdenRepository ordenRepo,
                            ISyncEstadoRepository syncRepo, AccesoLocalesService acceso) {
        this.props = props;
        this.ordenRepo = ordenRepo;
        this.syncRepo = syncRepo;
        this.acceso = acceso;
    }

    @Transactional(readOnly = true)
    public CoberturaDto calcular(Usuario usuario, LocalDate desde, LocalDate hasta) {
        LocalDate ayer = LocalDate.now(ZoneId.of(props.getZona())).minusDays(1);
        LocalDate fin = hasta.isAfter(ayer) ? ayer : hasta;
        LocalDate ini = desde;
        List<FilaCobertura> filas = new ArrayList<>();
        if (fin.isBefore(ini)) return new CoberturaDto(filas, false);
        if (ini.plusDays(MAX_DIAS).isBefore(fin)) ini = fin.minusDays(MAX_DIAS);

        Map<String, Set<LocalDate>> conDatos = new HashMap<>();
        for (Object[] r : ordenRepo.diasConDatos(ini, fin)) {
            conDatos.computeIfAbsent(((String) r[0]).toLowerCase(), k -> new HashSet<>()).add((LocalDate) r[1]);
        }

        for (ToteatProperties.Local local : props.getLocales()) {
            String nombre = local.getNombre();
            if (nombre == null || nombre.isBlank()) continue;
            if (!acceso.puedeVerLocal(usuario, nombre)) continue;

            LocalDate ultima = syncRepo.findByLocalNombreIgnoreCase(nombre)
                    .map(SyncEstado::getUltimaFechaSincronizada).orElse(null);

            if (!local.estaCompleto()) {
                filas.add(new FilaCobertura(nombre, true,
                        "Configuración incompleta (faltan credenciales de Toteat)", List.of(), ultima));
                continue;
            }

            Set<LocalDate> dias = conDatos.getOrDefault(nombre.toLowerCase(), Set.of());
            if (dias.isEmpty()) {
                filas.add(new FilaCobertura(nombre, true,
                        "No hay ventas cargadas en este rango", List.of(), ultima));
                continue;
            }

            List<Rango> faltantes = new ArrayList<>();
            LocalDate inicioHueco = null;
            for (LocalDate d = ini; !d.isAfter(fin); d = d.plusDays(1)) {
                if (!dias.contains(d)) {
                    if (inicioHueco == null) inicioHueco = d;
                } else if (inicioHueco != null) {
                    faltantes.add(rango(inicioHueco, d.minusDays(1)));
                    inicioHueco = null;
                }
            }
            if (inicioHueco != null) faltantes.add(rango(inicioHueco, fin));

            if (!faltantes.isEmpty()) {
                filas.add(new FilaCobertura(nombre, false, null, faltantes, ultima));
            }
        }

        filas.sort(Comparator.comparing(FilaCobertura::local));
        return new CoberturaDto(filas, !filas.isEmpty());
    }

    private static Rango rango(LocalDate desde, LocalDate hasta) {
        return new Rango(desde, hasta, (int) (hasta.toEpochDay() - desde.toEpochDay()) + 1);
    }
}