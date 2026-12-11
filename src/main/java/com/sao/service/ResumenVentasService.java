package com.sao.service;

import com.sao.dto.ResumenVentasDto;
import com.sao.dto.ResumenVentasDto.FilaMedio;
import com.sao.dto.ResumenVentasDto.FilaResumen;
import com.sao.model.Usuario;
import com.sao.repository.IReporteRepository;
import com.sao.util.Num;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Equivalente al "Resumen de ventas" de Toteat, más la separación de lo cobrado en medios no fiscalizados. */
@Service
public class ResumenVentasService {

    private final IReporteRepository repo;
    private final AccesoLocalesService acceso;

    public ResumenVentasService(IReporteRepository repo, AccesoLocalesService acceso) {
        this.repo = repo;
        this.acceso = acceso;
    }

    @Transactional(readOnly = true)
    public ResumenVentasDto calcular(Usuario usuario, LocalDate desde, LocalDate hasta) {
        LocalDate d = desde, h = hasta;   // por fecha de turno, igual que Toteat

        List<FilaResumen> locales = new ArrayList<>();
        for (Object[] r : repo.resumenPorLocal(d, h)) {
            String local = (String) r[0];
            if (!acceso.puedeVerLocal(usuario, local)) continue;
            locales.add(new FilaResumen(local, Num.m2(r[1]), Num.m2(r[2]), Num.m2(r[3]), Num.m2(r[4]),
                    Num.lng(r[5]), Num.lng(r[6]), Num.m2(r[7]), Num.m2(r[8])));
        }

        List<FilaMedio> medios = new ArrayList<>();
        for (Object[] r : repo.pagosPorLocalYMedio(d, h)) {
            String local = (String) r[0];
            if (!acceso.puedeVerLocal(usuario, local)) continue;
            medios.add(new FilaMedio(local, (String) r[1], Boolean.TRUE.equals(r[2]), Num.m2(r[3]), Num.lng(r[4])));
        }

        locales.sort(Comparator.comparing(FilaResumen::local));
        return new ResumenVentasDto(locales, medios);
    }
}
