package com.sao.service;

import com.sao.dto.ToteatPagoDto;
import com.sao.model.*;
import com.sao.repository.*;
import com.sao.util.Num;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.*;
import java.util.logging.Logger;

@Service
public class OrdenImportService {

    private static final Logger LOG = Logger.getLogger(OrdenImportService.class.getName());
    private static final double[] ALICUOTAS = {0, 2.5, 5, 10.5, 21, 27};
    private static final int MAX_TEXTO = 250; // las columnas String de JPA son varchar(255)

    private final IOrdenRepository ordenRepo;
    private final IProductoRepository productoRepo;
    private final IMedioPagoRepository medioRepo;
    private final List<String> mediosNoFiscales;
    private final int turnoCorteHoras;
    private final boolean diagnostico;

    public OrdenImportService(IOrdenRepository ordenRepo, IProductoRepository productoRepo,
                              IMedioPagoRepository medioRepo,
                              @Value("#{'${toteat.medios-no-fiscales:Efectivo Efectivo,Consumo Personal,Consumo 100% - Societarios}'.split(',')}") List<String> mediosNoFiscales,
                              @Value("${toteat.turno-corte-horas:4}") int turnoCorteHoras,
                              @Value("${toteat.diagnostico:false}") boolean diagnostico) {
        this.ordenRepo = ordenRepo;
        this.productoRepo = productoRepo;
        this.medioRepo = medioRepo;
        this.mediosNoFiscales = mediosNoFiscales;
        this.turnoCorteHoras = turnoCorteHoras;
        this.diagnostico = diagnostico;
    }

    @Transactional
    public int importar(String localNombre, List<ToteatPagoDto> pagos) {
        return importar(localNombre, pagos, null);
    }

    @Transactional
    public int importar(String localNombre, List<ToteatPagoDto> pagos, LocalDate fechaTurno) {
        Map<String, Producto> productos = new HashMap<>();
        Map<String, MedioPago> medios = new HashMap<>();
        int nuevas = 0, prueba = 0, sinId = 0, sinFecha = 0;

        if (diagnostico) diagnosticar(localNombre, pagos, fechaTurno);

        for (ToteatPagoDto p : pagos) {
            if (p == null || p.paymentId() == null) {
                sinId++;
                continue;
            }
            try {
                if (esVentaDePrueba(p)) {
                    prueba++;
                    if (diagnostico) LOG.info("[DIAG] descartado (venta de prueba) " + localNombre + " " + describir(p));
                    continue;
                }

                Orden vieja = ordenRepo.findByToteatOrdenId(localNombre + ":" + p.paymentId()).orElse(null);
                Orden o = construirOrden(localNombre, p, fechaTurno, productos, medios);
                if (o == null) {
                    sinFecha++;
                    if (diagnostico) LOG.info("[DIAG] descartado (sin fecha) " + localNombre + " " + describir(p));
                    continue;
                }

                if (vieja == null) {
                    ordenRepo.save(o);
                    nuevas++;
                    continue;
                }

                // Ya existía: conservar cómo se contó (ticket/comensales) y reemplazar solo si cambió algo
                o.setCuentaOrden(vieja.getCuentaOrden());
                o.setCantidadComensales(vieja.getCantidadComensales());
                if (cambio(vieja, o)) {
                    ordenRepo.delete(vieja);   // borra también detalles y pagos (cascade)
                    ordenRepo.flush();         // necesario por el unique de toteatOrdenId
                    ordenRepo.save(o);
                    LOG.info("[Toteat] Orden actualizada: " + o.getToteatOrdenId());
                }
            } catch (RuntimeException e) {
                LOG.severe("[Toteat] Falló el pago " + localNombre + ":" + p.paymentId()
                        + " (orden " + p.orderId() + ", cierre " + p.dateClosed() + "): "
                        + e.getClass().getSimpleName());
                throw e;
            }
        }
        if (diagnostico) {
            LOG.info("[DIAG] " + localNombre + " " + fechaTurno + " resultado: recibidos=" + pagos.size()
                    + " nuevos=" + nuevas + " descartados{prueba=" + prueba + ", sinId=" + sinId + ", sinFecha=" + sinFecha + "}");
        }
        return nuevas;
    }

    // ---------- Diagnóstico (se activa con toteat.diagnostico=true) ----------
    private void diagnosticar(String local, List<ToteatPagoDto> pagos, LocalDate dia) {
        BigDecimal sumPayed = BigDecimal.ZERO, sumFormas = BigDecimal.ZERO;
        Map<Long, Integer> porPedido = new HashMap<>();
        int n = 0, formasRaras = 0, detalleRaro = 0;
        for (ToteatPagoDto p : pagos) {
            if (p == null) continue;
            n++;
            BigDecimal payed = Num.dec(p.payed());
            BigDecimal formas = p.paymentForms() == null ? BigDecimal.ZERO
                    : p.paymentForms().stream().map(f -> Num.dec(f.amount())).reduce(BigDecimal.ZERO, BigDecimal::add);
            List<ToteatPagoDto.Producto> lineas = p.products() == null ? List.of() : p.products();
            BigDecimal sumaLineas = lineas.stream().map(OrdenImportService::totalLinea).reduce(BigDecimal.ZERO, BigDecimal::add);
            sumPayed = sumPayed.add(payed);
            sumFormas = sumFormas.add(formas);
            if (p.orderId() != null) porPedido.merge(p.orderId(), 1, Integer::sum);

            if (formas.subtract(payed).abs().compareTo(BigDecimal.ONE) > 0 && formasRaras++ < 5) {
                LOG.info("[DIAG] formas de pago != payed en " + local + " " + describir(p));
            }
            if (sumaLineas.subtract(payed).abs().compareTo(BigDecimal.ONE) > 0 && detalleRaro++ < 5) {
                LOG.info("[DIAG] lineas != payed en " + local + " " + describir(p));
            }
        }
        long conVariosPagos = porPedido.values().stream().filter(c -> c > 1).count();
        LOG.info("[DIAG] " + local + " " + dia + " recibido: pagos=" + n + " suma(payed)=" + sumPayed
                + " suma(formas)=" + sumFormas + " pedidosConVariosPagos=" + conVariosPagos
                + " pagosConFormasDistintasDePayed=" + formasRaras + " pagosConLineasDistintasDePayed=" + detalleRaro);
    }

    private static String describir(ToteatPagoDto p) {
        List<ToteatPagoDto.Producto> lineas = p.products() == null ? List.of() : p.products();
        BigDecimal sumaLineas = lineas.stream().map(OrdenImportService::totalLinea).reduce(BigDecimal.ZERO, BigDecimal::add);
        StringBuilder formas = new StringBuilder();
        if (p.paymentForms() != null) {
            for (ToteatPagoDto.FormaPago f : p.paymentForms()) {
                formas.append(f.name()).append('/').append(f.method()).append('=').append(f.amount()).append(' ');
            }
        }
        return "pago=" + p.paymentId() + " orden=" + p.orderId() + " cierre=" + p.dateClosed()
                + " payed=" + p.payed() + " propina=" + p.gratuity() + " descuentos=" + p.discounts()
                + " sumaLineas=" + sumaLineas + " formas=[" + formas.toString().trim() + "]";
    }

    private static boolean cambio(Orden a, Orden b) {
        return !igual(a.getTotal(), b.getTotal()) || !igual(a.getImpuesto(), b.getImpuesto())
                || !igual(a.getDescuento(), b.getDescuento()) || !igual(a.getPropina(), b.getPropina())
                || !igual(a.getFiscalMonto(), b.getFiscalMonto())
                || !igual(a.getPorcentajeNoFiscal(), b.getPorcentajeNoFiscal())
                || !Objects.equals(a.getMedioPago(), b.getMedioPago())
                || !Objects.equals(a.getEstado(), b.getEstado())
                || a.isConsumoPersonal() != b.isConsumoPersonal();
    }

    private static boolean igual(BigDecimal x, BigDecimal y) {
        if (x == null || y == null) return x == y;
        return x.compareTo(y) == 0;
    }

    private static boolean esVentaDePrueba(ToteatPagoDto p) {
        return p.products() != null && !p.products().isEmpty()
                && p.products().stream().allMatch(x -> "FISCAL".equals(String.valueOf(x.id())));
    }

    /** Forma de pago de consumo interno: "Consumo Personal", "Consumo 100% - Societarios", etc. */
    private static boolean esConsumo(String nombre) {
        return nombre != null && nombre.trim().toLowerCase(Locale.ROOT).startsWith("consumo");
    }

    private Orden construirOrden(String local, ToteatPagoDto p, LocalDate fechaTurno,
                                 Map<String, Producto> cacheProd, Map<String, MedioPago> cacheMed) {
        LocalDateTime apertura = fecha(p.dateOpen());
        LocalDateTime cierre = fecha(p.dateClosed());
        if (cierre == null) cierre = apertura;
        if (cierre == null) return null;

        boolean notaCredito = "NC".equalsIgnoreCase(p.fiscalType()) || (p.payed() != null && Num.dec(p.payed()).signum() < 0);
        String idPedido = local + ":" + (p.orderId() != null ? p.orderId() : p.paymentId());

        List<ToteatPagoDto.Producto> lineas = p.products() == null ? List.of() : p.products();
        BigDecimal sumaLineas = lineas.stream().map(OrdenImportService::totalLinea).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal propina = Num.dec(p.gratuity());
        BigDecimal totalPago = p.payed() != null ? Num.dec(p.payed()).subtract(propina) : sumaLineas;

        boolean sinDetalle = lineas.isEmpty() || (sumaLineas.signum() == 0 && totalPago.signum() != 0);

        BigDecimal factor = BigDecimal.ONE;
        if (!sinDetalle && sumaLineas.signum() != 0 && totalPago.signum() != 0) {
            factor = totalPago.divide(sumaLineas, 10, RoundingMode.HALF_UP);
        }

        Orden o = new Orden();
        o.setToteatOrdenId(local + ":" + p.paymentId());
        o.setToteatPedidoId(idPedido);
        o.setLocalNombre(local);
        o.setFechaHora(cierre);
        o.setFechaApertura(apertura);
        o.setEstado(notaCredito ? "NotaCredito" : "Completada");
        o.setTipoFiscal(limpio(p.fiscalType()));
        o.setFechaTurno(fechaTurno != null ? fechaTurno : cierre.minusHours(turnoCorteHoras).toLocalDate());
        o.setMesa(limpio(p.tableName()));
        o.setZona(limpio(p.zoneName()));
        o.setMotivoDescuento(limpio(p.discountComment()));
        o.setFiscalMonto(p.fiscalAmt() == null ? null : Num.dec(p.fiscalAmt()));
        o.setFiscalNeto(p.fiscalNetAmt() == null ? null : Num.dec(p.fiscalNetAmt()));
        o.setFiscalIva(p.fiscalTaxAmt() == null ? null : Num.dec(p.fiscalTaxAmt()));
        o.setPropina(propina);

        // Formas de pago (si no vienen, se inventa una por el total)
        List<ToteatPagoDto.FormaPago> formas = (p.paymentForms() == null || p.paymentForms().isEmpty())
                ? List.of(new ToteatPagoDto.FormaPago(null, null, null, totalPago)) : p.paymentForms();

        // Consumo interno: SOLO por forma de pago. Un pedido con descuento del 100% pero abonado
        // con otra forma de pago cuenta como venta y como ticket.
        boolean tieneConsumo = formas.stream().anyMatch(f -> esConsumo(f.name()));
        BigDecimal restoNoConsumo = formas.stream().filter(f -> !esConsumo(f.name()))
                .map(f -> Num.dec(f.amount()).abs()).reduce(BigDecimal.ZERO, BigDecimal::add);
        boolean consumoPersonal = tieneConsumo && restoNoConsumo.signum() == 0;
        o.setConsumoPersonal(consumoPersonal);

        // Ticket / comensales: lo recibe el primer pago "contable" de cada pedido
        boolean yaHayCuenta = ordenRepo.existsByToteatPedidoIdAndCuentaOrdenGreaterThan(idPedido, 0);
        boolean cuenta = !yaHayCuenta && !notaCredito && !consumoPersonal;
        o.setCuentaOrden(cuenta ? 1 : 0);
        o.setCantidadComensales(cuenta && p.numberClients() != null ? p.numberClients() : 0);

        if (sinDetalle) {
            agregarDetalle(o, producto(cacheProd, "SIN-DETALLE", "Venta sin detalle", "Sin detalle", totalPago),
                    1, totalPago, Num.dec(p.taxes()), BigDecimal.ZERO, "Sin detalle");
        } else {
            for (ToteatPagoDto.Producto x : lineas) {
                BigDecimal bruto = totalLinea(x).multiply(factor).setScale(2, RoundingMode.HALF_UP);
                BigDecimal imp = Num.dec(x.taxes()).multiply(factor).setScale(2, RoundingMode.HALF_UP);
                BigDecimal desc = Num.dec(x.discounts()).abs().multiply(factor).setScale(2, RoundingMode.HALF_UP);
                int cant = x.quantity() == null ? 1 : Math.max(0, Num.dec(x.quantity()).setScale(0, RoundingMode.HALF_UP).intValue());
                String nombre = x.name() == null || x.name().isBlank() ? "Sin nombre" : corto(x.name().trim());
                String sku = x.id() == null ? corto("SIN-ID:" + nombre) : corto(String.valueOf(x.id()).trim());
                String categoria = x.hierarchyName() == null || x.hierarchyName().isBlank() ? "Sin categoría" : corto(x.hierarchyName().trim());

                agregarDetalle(o, producto(cacheProd, sku, nombre, categoria, bruto), cant, bruto, imp, desc, categoria);
                DetalleOrden det = o.getDetalles().get(o.getDetalles().size() - 1);
                det.setJerarquiaId(limpio(x.hierarchyId()));
                det.setModificador(x.lineReference() != null && Num.dec(x.lineReference()).signum() != 0);
            }
        }

        BigDecimal total = BigDecimal.ZERO, impuesto = BigDecimal.ZERO;
        for (DetalleOrden d : o.getDetalles()) {
            total = total.add(d.getSubtotal());
            impuesto = impuesto.add(d.getImpuesto());
        }
        o.setTotal(total);
        o.setImpuesto(impuesto);
        BigDecimal descuento = Num.dec(p.discounts()).abs().multiply(factor).setScale(2, RoundingMode.HALF_UP);
        o.setDescuento(total.signum() < 0 ? descuento.negate() : descuento);

        // Pagos + porcentaje no fiscal (sale SOLO de los medios de pago configurados como no fiscales)
        BigDecimal montoTotal = BigDecimal.ZERO, montoNoFiscal = BigDecimal.ZERO;
        List<String> nombres = new ArrayList<>();
        for (ToteatPagoDto.FormaPago f : formas) {
            MedioPago medio = medio(cacheMed, etiquetaMedio(f.name(), f.method()));
            BigDecimal monto = Num.dec(f.amount());
            boolean fiscal = !esNoFiscal(medio.getNombre());
            Pago pago = new Pago();
            pago.setOrden(o);
            pago.setMedioPago(medio.getNombre());
            pago.setMonto(monto);
            pago.setFiscalizado(fiscal);
            o.getPagos().add(pago);
            if (!nombres.contains(medio.getNombre())) nombres.add(medio.getNombre());

            BigDecimal abs = monto.abs();
            montoTotal = montoTotal.add(abs);
            if (!fiscal) montoNoFiscal = montoNoFiscal.add(abs);
        }
        BigDecimal porcNoFiscal = montoTotal.signum() == 0 ? BigDecimal.ZERO
                : montoNoFiscal.divide(montoTotal, 6, RoundingMode.HALF_UP).min(BigDecimal.ONE);
        o.setPorcentajeNoFiscal(consumoPersonal ? BigDecimal.ONE : porcNoFiscal);

        String app = detectarApp(p, nombres);
        o.setOrigenApp(app);
        o.setCanalVenta(calcularCanal(p, app));
        String resumenMedios = String.join(" + ", nombres);
        o.setMedioPago(resumenMedios.length() > MAX_TEXTO ? resumenMedios.substring(0, MAX_TEXTO) : resumenMedios);
        return o;
    }

    private static BigDecimal totalLinea(ToteatPagoDto.Producto x) {
        if (x.payed() != null) return Num.dec(x.payed());
        BigDecimal cantidad = x.quantity() == null ? BigDecimal.ONE : Num.dec(x.quantity());
        return Num.dec(x.netPrice()).multiply(cantidad);
    }

    private static String etiquetaMedio(String nombre, String metodo) {
        String m = metodo == null ? "" : metodo.trim().toUpperCase();
        if (m.equals("RAPPI")) return "Rappi";
        if (m.equals("PEDIDOS_YA")) return "PedidosYa";
        if (m.equals("CASH")) return "Efectivo";
        return normalizarMedio(nombre);
    }

    private static String detectarApp(ToteatPagoDto p, List<String> medios) {
        StringBuilder pagos = new StringBuilder();
        medios.forEach(m -> pagos.append(m).append('|'));
        if (p.paymentForms() != null) {
            for (ToteatPagoDto.FormaPago f : p.paymentForms()) {
                pagos.append(f.method()).append('|').append(f.name()).append('|');
            }
        }
        String a = normalizarApp(pagos.toString());
        String b = normalizarApp(p.comment());
        String c = normalizarApp(p.discountComment());
        if (a.contains("rappi") || b.startsWith("rappi") || c.startsWith("rappi")) return "Rappi";
        if (a.contains("pedidosya") || b.startsWith("pedidosya") || c.startsWith("pedidosya")) return "PedidosYa";
        if (a.contains("uber") || b.startsWith("uber") || c.startsWith("uber")) return "UberEats";
        return null;
    }

    private static String normalizarApp(String s) {
        return s == null ? "" : s.toLowerCase(Locale.ROOT).replace("_", "").replace(" ", "").trim();
    }

    private static String calcularCanal(ToteatPagoDto p, String app) {
        if (app != null) return "Delivery";
        if (p.tableId() instanceof Number n && n.doubleValue() < 0) return "Delivery";
        if ("delivery".equalsIgnoreCase(limpio(p.waiterName()))) return "Delivery";
        return "Local";
    }

    /** Texto opcional: null si está vacío y recortado a 250 caracteres (evita romper la inserción del día). */
    private static String limpio(String s) {
        if (s == null || s.isBlank()) return null;
        return corto(s.trim());
    }

    private static String corto(String s) {
        return s.length() > MAX_TEXTO ? s.substring(0, MAX_TEXTO) : s;
    }

    private void agregarDetalle(Orden o, Producto prod, int cant, BigDecimal bruto, BigDecimal imp,
                                BigDecimal desc, String categoria) {
        BigDecimal bruto2 = bruto.setScale(2, RoundingMode.HALF_UP);
        DetalleOrden d = new DetalleOrden();
        d.setOrden(o);
        d.setProducto(prod);
        d.setCantidad(cant);
        d.setPrecioUnitario(cant > 0 ? bruto2.divide(BigDecimal.valueOf(cant), 2, RoundingMode.HALF_UP) : bruto2);
        d.setSubtotal(bruto2);
        d.setImpuesto(imp.setScale(2, RoundingMode.HALF_UP));
        d.setDescuento(desc);
        d.setAlicuota(alicuota(bruto2, d.getImpuesto()));
        d.setCategoria(categoria);
        o.getDetalles().add(d);
    }

    static BigDecimal alicuota(BigDecimal bruto, BigDecimal impuesto) {
        BigDecimal cero = BigDecimal.ZERO.setScale(2);
        if (impuesto == null || impuesto.signum() == 0) return cero;
        BigDecimal base = bruto.subtract(impuesto);
        if (base.signum() == 0) return cero;
        double r = Math.abs(impuesto.doubleValue() / base.doubleValue() * 100.0);
        double mejor = ALICUOTAS[0];
        for (double a : ALICUOTAS) if (Math.abs(r - a) < Math.abs(r - mejor)) mejor = a;
        return BigDecimal.valueOf(mejor).setScale(2, RoundingMode.HALF_UP);
    }

    private Producto producto(Map<String, Producto> cache, String sku, String nombre, String categoria, BigDecimal precio) {
        return cache.computeIfAbsent(sku, k -> productoRepo.findBySku(k).orElseGet(() -> {
            Producto nuevo = new Producto();
            nuevo.setSku(k);
            nuevo.setNombre(nombre);
            nuevo.setPrecioActual(precio);
            nuevo.setCategoria(categoria);
            return productoRepo.save(nuevo);
        }));
    }

    private MedioPago medio(Map<String, MedioPago> cache, String nombre) {
        return cache.computeIfAbsent(nombre.toLowerCase(), k -> medioRepo.findByNombreIgnoreCase(nombre)
                .orElseGet(() -> medioRepo.save(new MedioPago(nombre, !esNoFiscal(nombre)))));
    }

    private boolean esNoFiscal(String nombre) {
        return mediosNoFiscales.stream().anyMatch(n -> n.trim().equalsIgnoreCase(nombre));
    }

    private static String normalizarMedio(String s) {
        if (s == null) return "Sin especificar";
        String limpio = s.replaceAll("[,\\s]+$", "").replaceAll("\\s+", " ").trim();
        return limpio.isEmpty() ? "Sin especificar" : corto(limpio);
    }

    private static LocalDateTime fecha(String s) {
        if (s == null || s.isBlank()) return null;
        try {
            return LocalDateTime.parse(s.trim().replace(' ', 'T'));
        } catch (DateTimeParseException e) {
            try { return OffsetDateTime.parse(s.trim()).toLocalDateTime(); }
            catch (DateTimeParseException e2) { return null; }
        }
    }
}