package com.sao.controller;

import com.google.gson.Gson;
import com.sao.model.Usuario;
import com.sao.repository.IOrdenRepository;
import com.sao.service.AccesoLocalesService;
import com.sao.service.ConsultaSqlService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestTemplate;

import java.util.*;

@RestController
@RequestMapping("/api/ia")
public class AiController {

    @Autowired
    private IOrdenRepository ordenRepository;

    @Autowired
    private AccesoLocalesService acceso;

    @Autowired
    private ConsultaSqlService consultaSqlService;

    private final Gson gson = new Gson();

    @Value("${cohere.api.key}")
    private String apiKey;

    private static final String COHERE_URL = "https://api.cohere.com/v2/chat";

    @PostMapping("/preguntar")
    public ResponseEntity<Map<String, Object>> preguntarAI(
            @RequestBody Map<String, Object> request,
            Authentication auth) {

        String preguntaUsuario = (String) request.get("pregunta");
        Map<String, Object> respuestaJson = new HashMap<>();

        try {
            Usuario usuario = acceso.usuarioActual(auth).orElse(null);
            if (usuario == null) {
                respuestaJson.put("respuesta", "Tu sesión no es válida. Ingresá de nuevo.");
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(respuestaJson);
            }

            StringBuilder contexto = new StringBuilder();
            contexto.append("Eres el asistente analítico corporativo de SÃO (medialunas & café). ")
                    .append("Puedes responder directamente o generar una consulta SQL para extraer datos precisos de las vistas seguras.\n")
                    .append(ConsultaSqlService.descripcionEsquema())
                    .append("\nFORMATO DE RESPUESTA OBLIGATORIO (JSON estricto sin comillas triples ni texto extra):\n")
                    .append("Si respondés con texto explicativo:\n")
                    .append("{\"respuesta\": \"texto explicativo\", \"tabla\": null, \"consulta\": null}\n")
                    .append("Si necesitás consultar la base de datos para responder con datos exactos, tablas, rankings, top 15, comparación o análisis detallado:\n")
                    .append("{\"respuesta\": \"breve texto\", \"tabla\": null, \"consulta\": \"SELECT ...\"}\n")
                    .append("\nPregunta del usuario: ").append(preguntaUsuario);

            RestTemplate restTemplate = new RestTemplate();
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            headers.set("Authorization", "Bearer " + apiKey);

            Map<String, Object> body = Map.of(
                    "model", "command-a-03-2025",
                    "messages", List.of(Map.of("role", "user", "content", contexto.toString()))
            );

            ResponseEntity<Map> aiResponse =
                    restTemplate.postForEntity(COHERE_URL, new HttpEntity<>(body, headers), Map.class);

            String textoCohere = extraerTextoDeRespuestaCohere(aiResponse.getBody());
            Map parsed = parsearJsonSeguro(textoCohere);

            String sqlGenerado = parsed != null ? (String) parsed.get("consulta") : null;
            String respuestaTexto = parsed != null ? (String) parsed.get("respuesta") : textoCohere;

            if (sqlGenerado != null && !sqlGenerado.isBlank()) {
                try {
                    ConsultaSqlService.Resultado resSql = consultaSqlService.ejecutar(usuario, sqlGenerado);
                    List<String> columnas = resSql.columnas();
                    List<List<String>> filasStr = new ArrayList<>();
                    for (List<Object> filaObj : resSql.filas()) {
                        List<String> fStr = new ArrayList<>();
                        for (Object o : filaObj) fStr.add(o != null ? o.toString() : "");
                        filasStr.add(fStr);
                    }
                    Map<String, Object> tablaMap = Map.of(
                            "columnas", columnas,
                            "filas", filasStr
                    );
                    respuestaJson.put("respuesta", respuestaTexto != null ? respuestaTexto : "Aquí tenés el resultado de la consulta:");
                    respuestaJson.put("tabla", tablaMap);
                    if (usuario.isEsAdmin()) {
                        respuestaJson.put("consulta", sqlGenerado);
                    }
                    return ResponseEntity.ok(respuestaJson);
                } catch (Exception e) {
                    respuestaJson.put("respuesta", respuestaTexto + " (Nota: La consulta generada requirió ajuste técnico: " + e.getMessage() + ")");
                    respuestaJson.put("tabla", null);
                    return ResponseEntity.ok(respuestaJson);
                }
            }

            respuestaJson.put("respuesta", respuestaTexto);
            respuestaJson.put("tabla", parsed != null ? parsed.get("tabla") : null);
            return ResponseEntity.ok(respuestaJson);

        } catch (HttpStatusCodeException e) {
            respuestaJson.put("respuesta", "La IA rechazó la consulta (" + e.getStatusCode() + ").");
            return ResponseEntity.status(HttpStatus.BAD_GATEWAY).body(respuestaJson);
        } catch (Exception e) {
            e.printStackTrace();
            respuestaJson.put("respuesta", "Ocurrió un error al procesar tu consulta con la IA.");
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(respuestaJson);
        }
    }

    private Map parsearJsonSeguro(String texto) {
        if (texto == null) return null;
        try {
            String limpio = texto.trim();
            if (limpio.startsWith("```json")) limpio = limpio.substring(7);
            else if (limpio.startsWith("```")) limpio = limpio.substring(3);
            if (limpio.endsWith("```")) limpio = limpio.substring(0, limpio.length() - 3);
            return gson.fromJson(limpio.trim(), Map.class);
        } catch (Exception e) {
            return null;
        }
    }

    @SuppressWarnings("unchecked")
    private String extraerTextoDeRespuestaCohere(Map body) {
        try {
            Map message = (Map) body.get("message");
            List<Map> content = (List<Map>) message.get("content");
            return (String) content.get(0).get("text");
        } catch (Exception e) {
            return "No se pudo interpretar la respuesta de Cohere.";
        }
    }
}