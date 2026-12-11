package com.sao.repository;

import com.sao.model.DetalleOrden;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;

@Repository
public interface IDetalleOrdenRepository extends JpaRepository<DetalleOrden, Long> {

    /**
     * Ventas e IVA REALES (los que calculó Toteat en cada línea), por local y alícuota, en [desde, hasta).
     * Columnas: [0] local, [1] alícuota, [2] venta con IVA, [3] IVA,
     *           [4] venta cobrada en medios no fiscalizados, [5] IVA de esa venta.
     */
    @Query("SELECT o.localNombre, d.alicuota, SUM(d.subtotal), SUM(d.impuesto), " +
            "SUM(d.subtotal * o.porcentajeNoFiscal), SUM(d.impuesto * o.porcentajeNoFiscal) " +
            "FROM DetalleOrden d JOIN d.orden o " +
            "WHERE o.fechaTurno >= :desde AND o.fechaTurno <= :hasta " +
            "GROUP BY o.localNombre, d.alicuota")
    List<Object[]> ivaPorLocalYAlicuota(@Param("desde") LocalDate desde,
                                        @Param("hasta") LocalDate hasta);
}
