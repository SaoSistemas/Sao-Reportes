package com.sao.controller;

import com.sao.model.Usuario;
import com.sao.repository.IUsuarioRepository;
import jakarta.mail.internet.MimeMessage;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;

import java.util.*;

/**
 * La autorización (quién es admin, quién puede entrar) la resuelve SecurityConfig.
 * Acá la identidad sale de la sesión (Authentication), nunca de un encabezado.
 */
@RestController
@RequestMapping("/api/usuarios")
public class UsuarioController {

    private static final int MIN_PASSWORD = 8;

    // Solo los datos que manda el formulario de invitación (no se lee la entidad completa)
    public record InvitacionRequest(String username, String email, boolean esAdmin, List<String> localesPermitidos) {}

    @Autowired
    private IUsuarioRepository usuarioRepository;

    @Autowired
    private PasswordEncoder encoder;

    @Autowired(required = false)
    private JavaMailSender mailSender;

    @Value("${app.base-url:http://localhost:8080}")
    private String baseUrl;

    @Value("${spring.mail.username:}")
    private String remitente;

    // Solo devuelve datos seguros: sin contraseña ni token de invitación
    private Map<String, Object> resumen(Usuario u) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", u.getId());
        m.put("username", u.getUsername());
        m.put("email", u.getEmail());
        m.put("esAdmin", u.isEsAdmin());
        m.put("activo", u.isActivo());
        m.put("localesPermitidos", u.getLocalesPermitidos() == null ? List.of() : new ArrayList<>(u.getLocalesPermitidos()));
        return m;
    }

    @GetMapping
    public ResponseEntity<?> listar() {
        return ResponseEntity.ok(usuarioRepository.findAll().stream().map(this::resumen).toList());
    }

    @PostMapping
    public ResponseEntity<?> invitar(@RequestBody InvitacionRequest datos, Authentication auth) {
        String email = datos.email() == null ? "" : datos.email().trim();
        String username = datos.username() == null ? "" : datos.username().trim();

        if (email.isEmpty() || username.isEmpty() || !email.contains("@")) {
            return ResponseEntity.badRequest().body(Map.of("error", "Ingresá un usuario y un correo válidos."));
        }
        if (usuarioRepository.existsByEmailIgnoreCase(email)) {
            return ResponseEntity.badRequest().body(Map.of("error", "Ya existe un usuario con ese correo electrónico."));
        }
        if (usuarioRepository.existsByUsernameIgnoreCase(username)) {
            return ResponseEntity.badRequest().body(Map.of("error", "Ya existe un usuario con ese nombre."));
        }

        Usuario u = new Usuario();
        u.setUsername(username);
        u.setEmail(email);
        u.setEsAdmin(datos.esAdmin());
        u.setLocalesPermitidos(datos.esAdmin() || datos.localesPermitidos() == null
                ? new ArrayList<>() : new ArrayList<>(datos.localesPermitidos()));
        u.setActivo(false);
        u.setPassword(null); // Explícitamente en null hasta que active su cuenta por mail

        String token = UUID.randomUUID().toString();
        u.setTokenInvitacion(token);
        Usuario guardado = usuarioRepository.save(u);

        String link = baseUrl + "/activar.html?token=" + token;
        String quienInvita = nombreDeQuienInvita(auth);
        boolean enviado = enviarInvitacion(email, username, quienInvita, link);

        // El front muestra el link si el correo falló (o como respaldo si cae en spam)
        Map<String, Object> r = resumen(guardado);
        r.put("correoEnviado", enviado);
        r.put("linkActivacion", link);
        return ResponseEntity.ok(r);
    }

    private String nombreDeQuienInvita(Authentication auth) {
        if (auth == null || auth.getName() == null) return "Un administrador";
        return usuarioRepository.findByEmailIgnoreCase(auth.getName())
                .map(Usuario::getUsername)
                .filter(n -> n != null && !n.isBlank())
                .orElse("Un administrador");
    }

    /** Correo multipart (texto + HTML), asunto sobrio y Reply-To: menos probabilidad de ir a spam. */
    private boolean enviarInvitacion(String email, String username, String quienInvita, String link) {
        if (mailSender == null) return false;
        try {
            MimeMessage msg = mailSender.createMimeMessage();
            MimeMessageHelper h = new MimeMessageHelper(msg, true, "UTF-8");
            h.setTo(email);
            if (remitente != null && !remitente.isBlank()) {
                h.setFrom(remitente, "SÃO Reportes");
                h.setReplyTo(remitente);
            }
            h.setSubject("Tu acceso al panel de SÃO");

            String texto = "Hola " + username + ",\n\n"
                    + quienInvita + " te invitó al panel de reportes de SÃO.\n"
                    + "Para elegir tu contraseña y entrar, usá este enlace:\n\n" + link + "\n\n"
                    + "Si no esperabas este mensaje, podés ignorarlo.\n\nEquipo SÃO";

            String html = "<div style=\"font-family:Arial,sans-serif;max-width:480px;margin:auto;color:#2c2522\">"
                    + "<h2 style=\"margin-bottom:4px\">SÃO · Panel de reportes</h2>"
                    + "<p>Hola " + escHtml(username) + ",</p>"
                    + "<p>" + escHtml(quienInvita) + " te invitó al panel de reportes de SÃO. "
                    + "Para elegir tu contraseña y entrar, usá el siguiente botón:</p>"
                    + "<p style=\"margin:24px 0\"><a href=\"" + escHtml(link) + "\" "
                    + "style=\"background:#e36a18;color:#fff;padding:12px 24px;border-radius:999px;"
                    + "text-decoration:none;font-weight:bold\">Activar mi cuenta</a></p>"
                    + "<p style=\"font-size:13px;color:#6b5c52\">Si el botón no funciona, copiá este enlace en tu navegador:<br>"
                    + escHtml(link) + "</p>"
                    + "<p style=\"font-size:13px;color:#6b5c52\">Si no esperabas este mensaje, podés ignorarlo.</p>"
                    + "</div>";

            h.setText(texto, html);
            mailSender.send(msg);
            return true;
        } catch (Exception e) {
            System.err.println("Error al enviar el correo de invitación: " + e.getMessage());
            return false;
        }
    }

    private static String escHtml(String s) {
        return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    // Público: activa la cuenta con el token del correo y fija la contraseña
    @PostMapping("/activar")
    public ResponseEntity<?> activar(@RequestBody Map<String, String> body) {
        String token = body.get("token");
        String password = body.get("password");

        if (token == null || token.isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "Token de invitación inválido."));
        }
        if (password == null || password.length() < MIN_PASSWORD) {
            return ResponseEntity.badRequest().body(Map.of("error", "La contraseña debe tener al menos " + MIN_PASSWORD + " caracteres."));
        }
        Usuario u = usuarioRepository.findByTokenInvitacion(token).orElse(null);
        if (u == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "Token de invitación inválido o ya utilizado."));
        }
        u.setPassword(encoder.encode(password));
        u.setActivo(true);
        u.setTokenInvitacion(null);
        usuarioRepository.save(u);
        return ResponseEntity.ok(Map.of("mensaje", "Cuenta activada correctamente"));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<?> eliminar(@PathVariable Long id, Authentication auth) {
        Usuario objetivo = usuarioRepository.findById(id).orElse(null);
        if (objetivo == null) return ResponseEntity.status(404).body(Map.of("error", "Usuario no encontrado"));
        if (objetivo.getEmail().equalsIgnoreCase(auth.getName())) {
            return ResponseEntity.badRequest().body(Map.of("error", "No podés eliminar tu propio usuario."));
        }
        usuarioRepository.deleteById(id);
        return ResponseEntity.ok(Map.of("mensaje", "Usuario eliminado"));
    }

    // Cambia la contraseña del usuario que tiene la sesión abierta
    @PutMapping("/cambiar-password")
    public ResponseEntity<?> cambiarPassword(@RequestBody Map<String, String> body, Authentication auth) {
        Usuario u = usuarioRepository.findByEmailIgnoreCase(auth.getName()).orElse(null);
        if (u == null) return ResponseEntity.status(404).body(Map.of("error", "Usuario no encontrado"));

        String actual = body.get("passwordActual");
        String nueva = body.get("nuevaPassword");

        if (nueva == null || nueva.length() < MIN_PASSWORD) {
            return ResponseEntity.badRequest().body(Map.of("error", "La nueva contraseña debe tener al menos " + MIN_PASSWORD + " caracteres."));
        }

        String guardada = u.getPassword();
        boolean tieneClave = guardada != null && !guardada.isEmpty();
        if (tieneClave) { // la contraseña actual es SIEMPRE obligatoria
            boolean ok = actual != null && (guardada.startsWith("$2") ? encoder.matches(actual, guardada) : guardada.equals(actual));
            if (!ok) return ResponseEntity.badRequest().body(Map.of("error", "La contraseña actual es incorrecta"));
        }

        u.setPassword(encoder.encode(nueva));
        usuarioRepository.save(u);
        return ResponseEntity.ok(Map.of("mensaje", "Contraseña actualizada con éxito"));
    }
}