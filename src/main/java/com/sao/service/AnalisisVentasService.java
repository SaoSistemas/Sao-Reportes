package com.sao.service;

import com.sao.dto.ReportesAnalisisDto.*;
import com.sao.model.Usuario;
import com.sao.repository.IReporteRepository;
import com.sao.util.Num;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
public class AnalisisVentasService {

    private final IReporteRepository repo;
    private final AccesoLocalesService acceso;

    public AnalisisVentasService(IReporteRepository repo, AccesoLocalesService acceso) {
        this.repo = repo;
        this.acceso = acceso;
    }

    @Transactional(readOnly = true)
    public List<FilaDescuento> descuentos(Usuario u, LocalDate desde, LocalDate hasta) {
        List<FilaDescuento> res = new ArrayList<>();
        for (Object[] r : repo.descuentosPorMotivo(desde, hasta)) {
            String local = (String) r[0];
            if (!acceso.puedeVerLocal(u, local)) continue;
            res.add(new FilaDescuento(local, motivo((String) r[1]), Boolean.TRUE.equals(r[2]),
                    Num.lng(r[3]), Num.m2(r[4])));
        }
        return res;
    }

    @Transactional(readOnly = true)
    public List<FilaCategoria> categorias(Usuario u, LocalDate desde, LocalDate hasta) {
        List<FilaCategoria> res = new ArrayList<>();
        for (Object[] r : repo.ventasPorCategoria(desde, hasta)) {
            String local = (String) r[0];
            if (!acceso.puedeVerLocal(u, local)) continue;
            String cat = r[1] == null || ((String) r[1]).isBlank() ? "Sin categoría" : (String) r[1];
            res.add(new FilaCategoria(local, cat, Num.m2(r[2]), Num.lng(r[3])));
        }
        return res;
    }

    @Transactional(readOnly = true)
    public List<FilaHora> horas(Usuario u, LocalDate desde, LocalDate hasta) {
        List<FilaHora> res = new ArrayList<>();
        for (Object[] r : repo.ventasPorHora(desde, hasta)) {
            String local = (String) r[0];
            if (!acceso.puedeVerLocal(u, local)) continue;
            res.add(new FilaHora(local, ((Number) r[1]).intValue(), Num.m2(r[2]), Num.lng(r[3])));
        }
        return res;
    }

    /**
     * Devuelve filas [local, producto, categoria, monto, cantidad] SIN cortar en 15:
     * la pantalla suma entre los locales que estén tildados y recién ahí arma el Top 15.
     */
    @Transactional(readOnly = true)
    public List<Object[]> topProductos(Usuario u, LocalDate desde, LocalDate hasta) {
        List<Object[]> res = new ArrayList<>();
        for (Object[] r : repo.topProductosPorLocal(desde, hasta)) {
            if (acceso.puedeVerLocal(u, (String) r[0])) res.add(r);
        }
        return res;
    }

    /** Devuelve filas [local, canal, monto, tickets]. Canal: Salón, Take Away, Mostrador, Rappi, PedidosYa, UberEats, Otros. */
    @Transactional(readOnly = true)
    public List<Object[]> canales(Usuario u, LocalDate desde, LocalDate hasta) {
        Map<String, Object[]> agg = new LinkedHashMap<>();
        for (Object[] r : repo.ventasPorCanal(desde, hasta)) {
            String local = (String) r[0];
            if (!acceso.puedeVerLocal(u, local)) continue;
            String canal = canal((String) r[1], (String) r[2]);
            Object[] x = agg.computeIfAbsent(local + "|" + canal, k -> new Object[]{local, canal, BigDecimal.ZERO, 0L});
            x[2] = ((BigDecimal) x[2]).add(Num.m2(r[3]));
            x[3] = (Long) x[3] + Num.lng(r[4]);
        }
        return new ArrayList<>(agg.values());
    }

    @Transactional(readOnly = true)
    public List<Object[]> notasCredito(Usuario u, LocalDate desde, LocalDate hasta) {
        List<Object[]> res = new ArrayList<>();
        for (Object[] r : repo.notasCreditoPorLocal(desde, hasta)) {
            if (acceso.puedeVerLocal(u, (String) r[0])) res.add(r);
        }
        return res;
    }

    @Transactional(readOnly = true)
    public List<Object[]> consumoPersonal(Usuario u, LocalDate desde, LocalDate hasta) {
        List<Object[]> res = new ArrayList<>();
        for (Object[] r : repo.consumoPersonalPorLocal(desde, hasta)) {
            if (acceso.puedeVerLocal(u, (String) r[0])) res.add(r);
        }
        return res;
    }

    // Ya no se muestra en pantalla (era igual a "Ventas por categoría"); se deja para no romper el controller.
    @Transactional(readOnly = true)
    public List<Object[]> unidadesNegocio(Usuario u, LocalDate desde, LocalDate hasta) {
        List<Object[]> res = new ArrayList<>();
        for (Object[] r : repo.unidadesNegocio(desde, hasta)) {
            if (acceso.puedeVerLocal(u, (String) r[0])) res.add(r);
        }
        return res;
    }

    private static String canal(String app, String mesa) {
        if (app != null && !app.isBlank()) return app;
        String m = mesa == null ? "" : mesa.trim().toUpperCase(Locale.ROOT);
        return switch (m) {
            case "SALON" -> "Salón";
            case "TAKE" -> "Take Away";
            case "PERSONAL", "SAO", "FESERLANA" -> "Personal";
            case "VIRTUAL" -> "Virtual";
            default -> "Otros";
        };
    }

    private static String motivo(String s) {
        if (s == null || s.isBlank()) return "Sin motivo";
        return s.trim().replaceAll("\\s+", " ");
    }
}