    package com.sao.service;

    import com.sao.model.Orden;
    import com.sao.repository.IOrdenRepository;
    import org.springframework.stereotype.Service;

    import java.math.BigDecimal;
    import java.util.List;

    @Service
    public class OrdenService {

        private final IOrdenRepository ordenRepository;

        public OrdenService(IOrdenRepository ordenRepository) {
            this.ordenRepository = ordenRepository;
        }

        public List<Orden> obtenerTodasLasOrdenes() {
            return ordenRepository.findAllByOrderByFechaHoraDesc();
        }

        public BigDecimal obtenerFacturacionTotalPorLocal(String localNombre) {
            BigDecimal total = ordenRepository.sumarTotalVentasPorLocal(localNombre);
            return total != null ? total : BigDecimal.ZERO;
        }

        public List<Orden> obtenerOrdenesPorMedioPago(String medioPago) {
            return ordenRepository.findByMedioPago(medioPago);
        }
    }