package com.sao.repository;

import com.sao.model.MedioPago;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface IMedioPagoRepository extends JpaRepository<MedioPago, Long> {
    Optional<MedioPago> findByNombreIgnoreCase(String nombre);
}
