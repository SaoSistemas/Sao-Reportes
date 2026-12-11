package com.sao.repository;

import com.sao.model.Orden;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface IOrdenRepository extends JpaRepository<Orden, Long> {

    Optional<Orden> findByToteatOrdenId(String toteatOrdenId);

    List<Orden> findAllByOrderByFechaHoraDesc();

    @Query("SELECT SUM(o.total) FROM Orden o WHERE o.localNombre = :localNombre AND o.consumoPersonal = false")
    BigDecimal sumarTotalVentasPorLocal(@Param("localNombre") String localNombre);

    List<Orden> findByMedioPago(String medioPago);

    boolean existsByToteatPedidoId(String toteatPedidoId);

    // Consulta agregada optimizada por local y día (excluyendo consumo personal)
    @Query("SELECT o.localNombre, o.fechaTurno, SUM(o.total), SUM(o.impuesto), SUM(o.cuentaOrden) " +
            "FROM Orden o WHERE o.fechaTurno BETWEEN :d AND :h AND o.consumoPersonal = false " +
            "GROUP BY o.localNombre, o.fechaTurno")
    List<Object[]> ventasPorLocalYDia(@Param("d") LocalDate d, @Param("h") LocalDate h);

    @Query("SELECT DISTINCT o.localNombre, o.fechaTurno FROM Orden o " +
            "WHERE o.fechaTurno BETWEEN :d AND :h AND o.consumoPersonal = false")
    List<Object[]> diasConDatos(@Param("d") LocalDate d, @Param("h") LocalDate h);

    @Query("SELECT o.toteatPedidoId FROM Orden o WHERE o.toteatPedidoId IN :ids")
    List<String> pedidosExistentes(@Param("ids") Collection<String> ids);

    boolean existsByToteatPedidoIdAndCuentaOrdenGreaterThan(String toteatPedidoId, Integer cuentaOrden);
}