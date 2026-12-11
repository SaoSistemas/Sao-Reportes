package com.sao.repository;

import com.sao.model.SyncEstado;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import java.util.Optional;

@Repository
public interface ISyncEstadoRepository extends JpaRepository<SyncEstado, Long> {
    Optional<SyncEstado> findByLocalNombreIgnoreCase(String localNombre);
}