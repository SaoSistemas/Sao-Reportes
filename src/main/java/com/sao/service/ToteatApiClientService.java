package com.sao.service;

import com.sao.config.ToteatProperties;
import com.sao.dto.ToteatPagoDto;
import com.sao.dto.ToteatVentasRespuesta;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;

/**
 * Hace los pedidos HTTP a GET /sales de Toteat. No guarda nada: solo devuelve los pagos.
 * Respeta una espera mínima entre pedidos (toteat.api.intervalo-min-ms) para todos los locales juntos.
 * El token nunca se escribe en los logs.
 */
@Component
public class ToteatApiClientService {

    private static final Logger LOG = Logger.getLogger(ToteatApiClientService.class.getName());
    private static final DateTimeFormatter FECHA_API = DateTimeFormatter.ofPattern("yyyyMMdd");

    private final ToteatProperties props;
    private final RestClient http;
    /** Último pedido por token (Toteat limita por token, no en total). */
    private final Map<String, Long> ultimoPedidoPorToken = new ConcurrentHashMap<>();
    private final Map<String, Object> candados = new ConcurrentHashMap<>();

    public ToteatApiClientService(ToteatProperties props) {
        this.props = props;
        HttpClient jdk = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(jdk);
        factory.setReadTimeout(Duration.ofSeconds(props.getTimeoutSegundos()));
        this.http = RestClient.builder().requestFactory(factory).build();
    }

    /** Pagos de las órdenes cerradas del local entre las dos fechas (ambas incluidas). */
    public List<ToteatPagoDto> ventas(ToteatProperties.Local local, LocalDate desde, LocalDate hasta) {
        esperarTurno(nvl(local.getToken()));

        URI uri = UriComponentsBuilder.fromUriString(props.getBaseUrl() + "/sales")
                .queryParam("ini", FECHA_API.format(desde))
                .queryParam("end", FECHA_API.format(hasta))
                .queryParam("xir", nvl(local.getXir()))
                .queryParam("xil", nvl(local.getXil()))
                .queryParam("xiu", nvl(local.getXiu()))
                .queryParam("xapitoken", local.getToken())
                .encode().build().toUri();

        ResponseEntity<ToteatVentasRespuesta> resp;
        try {
            resp = http.get().uri(uri).accept(MediaType.APPLICATION_JSON)
                    .retrieve().toEntity(ToteatVentasRespuesta.class);
        } catch (RestClientResponseException e) {
            boolean limite = e.getStatusCode().value() == 429;
            String cuerpo = e.getResponseBodyAsString();
            if (cuerpo.length() > 200) cuerpo = cuerpo.substring(0, 200);
            throw new ToteatApiException("HTTP " + e.getStatusCode().value() + " para "
                    + local.getNombre() + ": " + cuerpo, limite);
        } catch (Exception e) {
            // Ojo: el mensaje de la excepción puede traer la URL (con el token); se muestra solo la clase.
            throw new ToteatApiException("No se pudo conectar para " + local.getNombre() + " (" + e.getClass().getSimpleName() + ")", false);
        }

        ToteatVentasRespuesta body = resp.getBody();
        if (body == null) {
            throw new ToteatApiException("Respuesta vacía para " + local.getNombre(), false);
        }
        if (!Boolean.TRUE.equals(body.ok())) {
            String motivo = String.valueOf(body.msg());
            throw new ToteatApiException("Toteat rechazó el pedido de " + local.getNombre() + ": " + motivo, pareceLimite(motivo));
        }
        return body.data() == null ? List.of() : body.data();
    }

    /** Bloquea hasta que haya pasado el intervalo mínimo desde el pedido anterior DE ESE TOKEN. */
    private void esperarTurno(String token) {
        // Un candado por token: un local que espera su segundo NO frena a los demás locales.
        synchronized (candados.computeIfAbsent(token, k -> new Object())) {
            long ultimo = ultimoPedidoPorToken.getOrDefault(token, 0L);
            long espera = props.getIntervaloMinMs() - (System.currentTimeMillis() - ultimo);
            if (espera > 0) {
                try {
                    Thread.sleep(espera);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new ToteatApiException("Sincronización interrumpida", true);
                }
            }
            ultimoPedidoPorToken.put(token, System.currentTimeMillis());
        }
    }

    /** No sabemos cómo redacta Toteat el error de límite; esto detecta las palabras más probables. */
    private static boolean pareceLimite(String motivo) {
        String m = motivo.toLowerCase(Locale.ROOT);
        return m.contains("minut") || m.contains("limit") || m.contains("límite") || m.contains("too many");
    }

    private static String nvl(String s) {
        return s == null ? "" : s.trim();
    }

    /** Falla al hablar con Toteat. "limite" = conviene frenar todo el ciclo y reintentar más tarde. */
    public static class ToteatApiException extends RuntimeException {
        private final boolean limite;

        public ToteatApiException(String mensaje, boolean limite) {
            super(mensaje);
            this.limite = limite;
        }

        public boolean esLimite() {
            return limite;
        }
    }
}
