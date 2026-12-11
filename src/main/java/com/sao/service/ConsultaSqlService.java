package com.sao.service;

import com.sao.model.Usuario;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.sql.ResultSetMetaData;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.logging.Logger;
import java.util.regex.Pattern;

@Service
public class ConsultaSqlService {

    private static final Logger LOG = Logger.getLogger(ConsultaSqlService.class.getName());

    public static final int MAX_FILAS = 500;
    private static final int TIMEOUT_SEG = 15;
    private static final int MAX_LARGO_SQL = 4000;

    public record Resultado(List<String> columnas, List<List<Object>> filas, boolean truncado) {}

    public static class ConsultaInvalidaException extends RuntimeException {
        public ConsultaInvalidaException(String mensaje) {
            super(mensaje);
        }
    }

    private static final Pattern EMPIEZA_BIEN = Pattern.compile("^(select|with)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern LITERALES = Pattern.compile("'(?:[^']|'')*'");
    private static final Pattern CARACTERES_PROHIBIDOS = Pattern.compile("--|/\\*|\\*/|\"|`|:|\\?|\\$|;");
    private static final Pattern PALABRAS_PROHIBIDAS = Pattern.compile(
            "\\b(insert|update|delete|drop|alter|create|truncate|grant|revoke|merge|call|exec|execute|into|copy|set|"
                    + "lock|vacuum|analyze|pragma|attach|detach|replace|recursive|returning|commit|rollback|savepoint|"
                    + "do|load|handler|prepare|declare|listen|notify|show|use|database|schema|"
                    + "ordenes|detalle_orden|pago|productos|usuarios|usuario_locales|sync_estado|"
                    + "information_schema|pg_\\w+|sqlite_\\w+|mysql|sys|sleep|benchmark|dblink|lo_import|lo_export|"
                    + "load_file|outfile|dumpfile|version|current_user|session_user|user|current_setting|set_config|"
                    + "csvread|csvwrite|file_read|file_write|link_schema|runscript|script|openrowset|opendatasource|xp_\\w+)\\b",
            Pattern.CASE_INSENSITIVE);

    private final NamedParameterJdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final String motor;

    public ConsultaSqlService(DataSource dataSource, PlatformTransactionManager txManager) {
        JdbcTemplate base = new JdbcTemplate(dataSource);
        base.setMaxRows(MAX_FILAS + 1);
        base.setQueryTimeout(TIMEOUT_SEG);
        this.jdbc = new NamedParameterJdbcTemplate(base);

        this.tx = new TransactionTemplate(txManager);
        this.tx.setReadOnly(true);
        this.tx.setTimeout(TIMEOUT_SEG);

        String m;
        try {
            m = base.execute((ConnectionCallback<String>) c -> c.getMetaData().getDatabaseProductName());
        } catch (Exception e) {
            m = "desconocido";
        }
        this.motor = m == null ? "desconocido" : m;
    }

    public String motor() {
        return motor;
    }

    public Resultado ejecutar(Usuario usuario, String sqlIA) {
        String sql = validar(sqlIA);

        boolean admin = usuario.isEsAdmin();
        List<String> locales = (admin || usuario.getLocalesPermitidos() == null)
                ? List.of()
                : usuario.getLocalesPermitidos().stream()
                .filter(Objects::nonNull)
                .map(l -> l.toLowerCase(Locale.ROOT))
                .toList();

        String filtro = admin ? "1 = 1" : (locales.isEmpty() ? "1 = 0" : "LOWER(o.local_nombre) IN (:locales)");
        MapSqlParameterSource params = new MapSqlParameterSource();
        if (!admin && !locales.isEmpty()) params.addValue("locales", locales);

        String completo = "WITH " + vistas(filtro)
                + (sql.regionMatches(true, 0, "with", 0, 4) ? ", " + sql.substring(4).trim() : " " + sql);

        LOG.info("[IA] " + usuario.getEmail() + " ejecuta consulta SQL analítica.");

        return tx.execute(status -> jdbc.query(completo, params, (ResultSetExtractor<Resultado>) rs -> {
            ResultSetMetaData md = rs.getMetaData();
            int n = md.getColumnCount();
            List<String> columnas = new ArrayList<>();
            for (int i = 1; i <= n; i++) columnas.add(md.getColumnLabel(i));

            List<List<Object>> filas = new ArrayList<>();
            boolean truncado = false;
            while (rs.next()) {
                if (filas.size() >= MAX_FILAS) {
                    truncado = true;
                    break;
                }
                List<Object> fila = new ArrayList<>(n);
                for (int i = 1; i <= n; i++) fila.add(rs.getObject(i));
                filas.add(fila);
            }
            return new Resultado(columnas, filas, truncado);
        }));
    }

    static String validar(String sqlIA) {
        if (sqlIA == null || sqlIA.isBlank()) throw new ConsultaInvalidaException("El SQL está vacío.");

        String sql = sqlIA.trim();
        if (sql.endsWith(";")) sql = sql.substring(0, sql.length() - 1).trim();

        if (sql.length() > MAX_LARGO_SQL) throw new ConsultaInvalidaException("El SQL es demasiado largo.");
        if (sql.contains("\\")) throw new ConsultaInvalidaException("No uses barras invertidas.");
        if (!EMPIEZA_BIEN.matcher(sql).find()) throw new ConsultaInvalidaException("Solo se permite SELECT (o WITH ... SELECT).");

        String sinTextos = LITERALES.matcher(sql).replaceAll("''");
        if (sinTextos.contains("'")) throw new ConsultaInvalidaException("Comillas simples sin cerrar.");

        if (CARACTERES_PROHIBIDOS.matcher(sinTextos).find()) {
            throw new ConsultaInvalidaException("No uses ';', comentarios, comillas dobles, ':' ni '?'.");
        }
        var m = PALABRAS_PROHIBIDAS.matcher(sinTextos);
        if (m.find()) {
            throw new ConsultaInvalidaException("Palabra no permitida: '" + m.group() + "'. Usá solo v_ordenes, v_detalle y v_pagos.");
        }
        return sql;
    }

    private static String vistas(String filtro) {
        return "v_ordenes AS (SELECT o.id, o.local_nombre, o.fecha_turno, o.fecha_hora, o.fecha_apertura, o.total, "
                + "o.impuesto, o.descuento, o.propina, o.porcentaje_no_fiscal, o.medio_pago, o.estado, o.tipo_fiscal, "
                + "o.canal_venta, o.origen_app, o.mesa, o.zona, o.motivo_descuento, o.cantidad_comensales, "
                + "o.cuenta_orden, o.consumo_personal "
                + "FROM ordenes o WHERE " + filtro + "), "

                + "v_detalle AS (SELECT d.id, d.orden_id, o.local_nombre, o.fecha_turno, o.estado, o.consumo_personal, "
                + "p.sku, p.nombre AS producto, d.categoria, d.cantidad, d.precio_unitario, d.subtotal, d.impuesto, "
                + "d.descuento, d.alicuota, d.modificador, d.jerarquia_id "
                + "FROM detalle_orden d JOIN ordenes o ON o.id = d.orden_id JOIN productos p ON p.id = d.producto_id "
                + "WHERE " + filtro + "), "

                + "v_pagos AS (SELECT g.id, g.orden_id, o.local_nombre, o.fecha_turno, o.consumo_personal, "
                + "g.medio_pago, g.monto, g.fiscalizado "
                + "FROM pago g JOIN ordenes o ON o.id = g.orden_id WHERE " + filtro + ")";
    }

    public static String descripcionEsquema() {
        return """
                VISTAS DISPONIBLES (las únicas que podés consultar; ya vienen filtradas a los locales permitidos del usuario):
                
                v_ordenes: un cobro de Toteat por fila.
                  id, local_nombre, fecha_turno (DATE, día operativo), fecha_hora (TIMESTAMP de cierre), total,
                  impuesto, descuento, propina, porcentaje_no_fiscal (0 a 1), medio_pago, estado ('Completada' o 'NotaCredito'),
                  canal_venta ('Local' or 'Delivery'), origen_app ('Rappi', 'PedidosYa', 'UberEats' o NULL), mesa, zona,
                  motivo_descuento, cantidad_comensales, cuenta_orden (1 o 0), consumo_personal (boolean).
                  
                v_detalle: una línea de producto vendido por fila.
                  id, orden_id, local_nombre, fecha_turno, estado, consumo_personal, sku, producto, categoria,
                  cantidad, precio_unitario, subtotal, impuesto, descuento, alicuota, modificador (boolean), jerarquia_id.
                  
                v_pagos: una forma de pago por fila.
                  id, orden_id, local_nombre, fecha_turno, consumo_personal, medio_pago, monto, fiscalizado (boolean).
                """;
    }
}