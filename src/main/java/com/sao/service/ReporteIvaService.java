package com.sao.service;

import com.sao.dto.ReporteIvaDto;
import com.sao.dto.ReporteIvaDto.FilaIva;
import com.sao.model.Usuario;
import com.sao.repository.IDetalleOrdenRepository;
import com.sao.util.Num;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

/**
 * Ventas por alícuota de IVA. Usa el IVA REAL que informa Toteat en cada línea vendida
 * (no una tabla de categorías), así que las categorías mixtas como "Medialunas x 6" salen bien.
 */
@Service
public class ReporteIvaService {

    private static final BigDecimal REDUCIDA = new BigDecimal("10.5");
    private static final BigDecimal GENERAL = new BigDecimal("21");

    private final IDetalleOrdenRepository detalleRepo;
    private final AccesoLocalesService acceso;

    public ReporteIvaService(IDetalleOrdenRepository detalleRepo, AccesoLocalesService acceso) {
        this.detalleRepo = detalleRepo;
        this.acceso = acceso;
    }

    private static class Acum {
        BigDecimal b105 = BigDecimal.ZERO, i105 = BigDecimal.ZERO;
        BigDecimal b21 = BigDecimal.ZERO, i21 = BigDecimal.ZERO;
        BigDecimal sinIva = BigDecimal.ZERO;
        BigDecimal bOtras = BigDecimal.ZERO, iOtras = BigDecimal.ZERO;
        BigDecimal bNoFiscal = BigDecimal.ZERO, iNoFiscal = BigDecimal.ZERO;

        FilaIva toFila(String local) {
            return new FilaIva(local,
                    b105, b105.subtract(i105), i105,
                    b21, b21.subtract(i21), i21,
                    sinIva, bOtras, iOtras,
                    i105.add(i21).add(iOtras), bNoFiscal, iNoFiscal);
        }
    }

    @Transactional(readOnly = true)
    public ReporteIvaDto calcular(Usuario usuario, LocalDate desde, LocalDate hasta) {
        Map<String, Acum> porLocal = new TreeMap<>();
        Set<String> avisos = new TreeSet<>();

        for (Object[] r : detalleRepo.ivaPorLocalYAlicuota(desde, hasta)) {
            String local = (String) r[0];
            if (!acceso.puedeVerLocal(usuario, local)) continue;

            BigDecimal alic = r[1] == null ? BigDecimal.ZERO : Num.dec(r[1]);
            BigDecimal bruto = Num.m2(r[2]), iva = Num.m2(r[3]);
            Acum a = porLocal.computeIfAbsent(local, k -> new Acum());
            a.bNoFiscal = a.bNoFiscal.add(Num.m2(r[4]));
            a.iNoFiscal = a.iNoFiscal.add(Num.m2(r[5]));

            if (alic.compareTo(REDUCIDA) == 0) {
                a.b105 = a.b105.add(bruto); a.i105 = a.i105.add(iva);
            } else if (alic.compareTo(GENERAL) == 0) {
                a.b21 = a.b21.add(bruto); a.i21 = a.i21.add(iva);
            } else if (alic.signum() == 0) {
                a.sinIva = a.sinIva.add(bruto);
            } else {
                a.bOtras = a.bOtras.add(bruto); a.iOtras = a.iOtras.add(iva);
                avisos.add("Hay ventas con alícuota " + alic.stripTrailingZeros().toPlainString()
                        + "%: no tienen columna propia, pero están sumadas en el IVA total.");
            }
        }

        List<FilaIva> filas = porLocal.entrySet().stream().map(e -> e.getValue().toFila(e.getKey())).toList();
        return new ReporteIvaDto(filas, new ArrayList<>(avisos));
    }
}
