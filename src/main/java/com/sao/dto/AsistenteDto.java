package com.sao.dto;

import java.util.List;

/** Tipos que viajan entre el chat (app.js) y el asistente de IA. */
public final class AsistenteDto {

    private AsistenteDto() {}

    /** Un mensaje anterior del chat. "consulta" es el SQL que se usó para responderlo (si hubo). */
    public record Mensaje(String quien, String texto, String consulta) {}

    public record PreguntaRequest(String pregunta, List<Mensaje> historial) {}

    /**
     * columnas / filas: lo que se dibuja en pantalla (ya formateado en pesos argentinos).
     * crudo: los mismos datos sin formatear, para que el Excel tenga números reales.
     */
    public record Tabla(List<String> columnas, List<List<String>> filas, List<List<Object>> crudo) {}

    /** consulta: SQL usado. Solo se envía a administradores. */
    public record Respuesta(String respuesta, Tabla tabla, String consulta) {}
}