package com.sao.repository;

import com.sao.model.Orden;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;

public interface IReporteRepository extends Repository<Orden, Long> {

    // Resumen: sin consumo interno (personal / societarios)
    @Query("SELECT o.localNombre, SUM(o.total), SUM(o.descuento), SUM(o.impuesto), SUM(o.propina), " +
            "SUM(o.cantidadComensales), SUM(o.cuentaOrden), " +
            "SUM(o.total * o.porcentajeNoFiscal), SUM(o.impuesto * o.porcentajeNoFiscal) " +
            "FROM Orden o WHERE o.fechaTurno >= :desde AND o.fechaTurno <= :hasta AND o.consumoPersonal = false " +
            "GROUP BY o.localNombre")
    List<Object[]> resumenPorLocal(@Param("desde") LocalDate desde, @Param("hasta") LocalDate hasta);

    // Formas de pago: igual que Toteat, solo las que tienen monto (no lista los consumos en $0)
    @Query("SELECT o.localNombre, p.medioPago, p.fiscalizado, SUM(p.monto), COUNT(p) " +
            "FROM Pago p JOIN p.orden o WHERE o.fechaTurno >= :desde AND o.fechaTurno <= :hasta " +
            "AND o.consumoPersonal = false AND p.monto <> 0 " +
            "GROUP BY o.localNombre, p.medioPago, p.fiscalizado")
    List<Object[]> pagosPorLocalYMedio(@Param("desde") LocalDate desde, @Param("hasta") LocalDate hasta);

    @Query("SELECT DISTINCT o FROM Orden o LEFT JOIN FETCH o.pagos")
    List<Orden> todasConPagos();

    @Query("SELECT o.localNombre, o.motivoDescuento, o.consumoPersonal, COUNT(o), SUM(o.descuento) " +
            "FROM Orden o WHERE o.fechaTurno >= :desde AND o.fechaTurno <= :hasta AND o.descuento > 0 " +
            "GROUP BY o.localNombre, o.motivoDescuento, o.consumoPersonal")
    List<Object[]> descuentosPorMotivo(@Param("desde") LocalDate desde, @Param("hasta") LocalDate hasta);

    @Query("SELECT o.localNombre, d.categoria, SUM(d.subtotal), " +
            "SUM(CASE WHEN d.modificador = true THEN 0 WHEN o.estado = 'NotaCredito' THEN 0 - d.cantidad ELSE d.cantidad END) " +
            "FROM DetalleOrden d JOIN d.orden o " +
            "WHERE o.fechaTurno >= :desde AND o.fechaTurno <= :hasta AND o.consumoPersonal = false " +
            "GROUP BY o.localNombre, d.categoria")
    List<Object[]> ventasPorCategoria(@Param("desde") LocalDate desde, @Param("hasta") LocalDate hasta);

    @Query("SELECT o.localNombre, EXTRACT(HOUR FROM o.fechaHora), SUM(o.total), SUM(o.cuentaOrden) " +
            "FROM Orden o WHERE o.fechaTurno >= :desde AND o.fechaTurno <= :hasta AND o.consumoPersonal = false " +
            "GROUP BY o.localNombre, EXTRACT(HOUR FROM o.fechaHora)")
    List<Object[]> ventasPorHora(@Param("desde") LocalDate desde, @Param("hasta") LocalDate hasta);

    // --- REPORTES ADICIONALES (localNombre en el índice 0 para el filtrado) ---

    // [local, producto, categoria, monto, cantidad]. Se suma entre locales en la pantalla.
    @Query("SELECT o.localNombre, p.nombre, d.categoria, SUM(d.subtotal), " +
            "SUM(CASE WHEN d.modificador = true THEN 0 WHEN o.estado = 'NotaCredito' THEN 0 - d.cantidad ELSE d.cantidad END) " +
            "FROM DetalleOrden d JOIN d.orden o JOIN d.producto p " +
            "WHERE o.fechaTurno >= :desde AND o.fechaTurno <= :hasta AND o.consumoPersonal = false " +
            "AND (d.modificador IS NULL OR d.modificador = false) AND p.nombre <> 'Venta sin detalle' " +
            "GROUP BY o.localNombre, p.nombre, d.categoria")
    List<Object[]> topProductosPorLocal(@Param("desde") LocalDate desde, @Param("hasta") LocalDate hasta);

    // [local, origenApp, mesa, total, tickets]. El canal (Salón, Take Away, etc.) se arma en AnalisisVentasService.
    @Query("SELECT o.localNombre, o.origenApp, o.mesa, SUM(o.total), SUM(o.cuentaOrden) " +
            "FROM Orden o WHERE o.fechaTurno >= :desde AND o.fechaTurno <= :hasta AND o.consumoPersonal = false " +
            "GROUP BY o.localNombre, o.origenApp, o.mesa")
    List<Object[]> ventasPorCanal(@Param("desde") LocalDate desde, @Param("hasta") LocalDate hasta);

    @Query("SELECT o.localNombre, COUNT(o), SUM(o.total) " +
            "FROM Orden o WHERE o.fechaTurno >= :desde AND o.fechaTurno <= :hasta AND o.estado = 'NotaCredito' " +
            "GROUP BY o.localNombre")
    List<Object[]> notasCreditoPorLocal(@Param("desde") LocalDate desde, @Param("hasta") LocalDate hasta);

    @Query("SELECT o.localNombre, COUNT(o), SUM(o.total) " +
            "FROM Orden o WHERE o.fechaTurno >= :desde AND o.fechaTurno <= :hasta AND o.consumoPersonal = true " +
            "GROUP BY o.localNombre")
    List<Object[]> consumoPersonalPorLocal(@Param("desde") LocalDate desde, @Param("hasta") LocalDate hasta);

    @Query("SELECT o.localNombre, COALESCE(d.categoria, 'General'), SUM(d.subtotal), SUM(d.cantidad) " +
            "FROM DetalleOrden d JOIN d.orden o " +
            "WHERE o.fechaTurno >= :desde AND o.fechaTurno <= :hasta AND o.consumoPersonal = false " +
            "GROUP BY o.localNombre, COALESCE(d.categoria, 'General')")
    List<Object[]> unidadesNegocio(@Param("desde") LocalDate desde, @Param("hasta") LocalDate hasta);
}