package com.sao.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

@Component
@ConfigurationProperties(prefix = "toteat.api")
@Getter
@Setter
public class ToteatProperties {

    private boolean habilitado = true;
    private String baseUrl = "https://api.toteat.com/mw/or/1.0";
    private long intervaloMinMs = 1_100;
    private int hilos = 0;
    private int diasAtras = 1;
    private int diasPorPedido = 1;
    private LocalDate cargarDesde;
    private String zona = "America/Argentina/Buenos_Aires";
    private int timeoutSegundos = 60;

    private List<Local> locales = new ArrayList<>();

    @Getter
    @Setter
    public static class Local {
        private String nombre;
        private String xir;
        private String xil;
        private String xiu;
        private String token;
        private LocalDate cargarDesde;

        public boolean estaCompleto() {
            return nombre != null && !nombre.isBlank()
                    && xir != null && !xir.isBlank()
                    && xil != null && !xil.isBlank()
                    && xiu != null && !xiu.isBlank()
                    && token != null && !token.isBlank();
        }
    }
}