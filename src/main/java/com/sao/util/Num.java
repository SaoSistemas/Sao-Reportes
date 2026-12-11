package com.sao.util;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Conversiones tolerantes: Toteat a veces manda "12254," (texto con coma) en vez de un número. */
public final class Num {
    private Num() {}

    public static BigDecimal dec(Object v) {
        if (v == null) return BigDecimal.ZERO;
        if (v instanceof BigDecimal b) return b;
        if (v instanceof Number n) {
            try { return new BigDecimal(n.toString()); } catch (NumberFormatException e) { return BigDecimal.ZERO; }
        }
        String s = v.toString().trim().replaceAll("[^0-9,.\\-]", "").replaceAll("[,.]+$", "");
        if (s.isEmpty() || s.equals("-")) return BigDecimal.ZERO;
        int coma = s.lastIndexOf(','), punto = s.lastIndexOf('.');
        if (coma >= 0 && punto >= 0) {
            s = coma > punto ? s.replace(".", "").replace(',', '.') : s.replace(",", "");
        } else if (coma >= 0) {
            s = s.replace(',', '.');
        }
        try { return new BigDecimal(s); } catch (NumberFormatException e) { return BigDecimal.ZERO; }
    }

    /** Importe con 2 decimales (para resultados de consultas SQL). */
    public static BigDecimal m2(Object v) {
        return dec(v).setScale(2, RoundingMode.HALF_UP);
    }

    public static long lng(Object v) {
        return v instanceof Number n ? n.longValue() : 0L;
    }
}
