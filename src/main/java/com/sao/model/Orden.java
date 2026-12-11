package com.sao.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "ordenes")
@Getter
@Setter
@NoArgsConstructor
public class Orden {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(unique = true, nullable = false)
    private String toteatOrdenId;

    private String toteatPedidoId;

    @Column(nullable = false)
    private String localNombre;

    @Column(nullable = false)
    private LocalDateTime fechaHora;

    private LocalDateTime fechaApertura;

    @Column(nullable = false)
    private BigDecimal total;

    private String medioPago;
    private String estado;

    private BigDecimal impuesto = BigDecimal.ZERO;
    private BigDecimal descuento = BigDecimal.ZERO;
    private BigDecimal propina = BigDecimal.ZERO;

    @Column(precision = 9, scale = 6)
    private BigDecimal porcentajeNoFiscal = BigDecimal.ZERO;

    private String tipoFiscal;
    private String canalVenta;

    private LocalDate fechaTurno;
    private String mesa;
    private String zona;
    private String origenApp;
    private String motivoDescuento;

    private BigDecimal fiscalMonto;
    private BigDecimal fiscalNeto;
    private BigDecimal fiscalIva;
    private Integer cantidadComensales;

    private Integer cuentaOrden = 1;

    // Nuevo campo para identificar Consumo Personal y excluirlo de métricas
    private boolean consumoPersonal = false;

    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    @OneToMany(mappedBy = "orden", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<DetalleOrden> detalles = new ArrayList<>();

    @JsonIgnore
    @OneToMany(mappedBy = "orden", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<Pago> pagos = new ArrayList<>();
}