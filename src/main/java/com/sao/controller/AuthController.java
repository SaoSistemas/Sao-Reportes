package com.sao.controller;

import com.google.api.client.googleapis.auth.oauth2.GoogleIdToken;
import com.google.api.client.googleapis.auth.oauth2.GoogleIdTokenVerifier;
import com.google.api.client.http.javanet.NetHttpTransport;
import com.google.api.client.json.gson.GsonFactory;
import com.sao.model.Usuario;
import com.sao.repository.IUsuarioRepository;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final IUsuarioRepository usuarioRepository;
    private final PasswordEncoder encoder;
    private final GoogleIdTokenVerifier googleVerifier;
    private final SecurityContextRepository contextRepository = new HttpSessionSecurityContextRepository();

    public AuthController(IUsuarioRepository usuarioRepository,
                          PasswordEncoder encoder,
                          @Value("${google.client.id}") String googleClientId) {
        this.usuarioRepository = usuarioRepository;
        this.encoder = encoder;
        this.googleVerifier = new GoogleIdTokenVerifier.Builder(new NetHttpTransport(), GsonFactory.getDefaultInstance())
                .setAudience(Collections.singletonList(googleClientId))
                .build();
    }

    // ---------- Login con correo y contraseña ----------
    @PostMapping("/login")
    public ResponseEntity<?> login(@RequestBody Map<String, String> body,
                                   HttpServletRequest req, HttpServletResponse res) {
        String email = body.get("email");
        String password = body.get("password");

        Usuario u = (email == null || password == null)
                ? null
                : usuarioRepository.findByEmailIgnoreCase(email.trim()).orElse(null);

        if (u == null || !u.isActivo() || !passwordCorrecta(u, password)) {
            return ResponseEntity.status(401)
                    .body(Map.of("error", "Correo o contraseña inválidos, o cuenta no activada"));
        }
        return ResponseEntity.ok(iniciarSesion(u, req, res));
    }

    // ---------- Login con Google: el servidor VERIFICA el token firmado, nunca confía en un email suelto ----------
    @PostMapping("/google")
    public ResponseEntity<?> google(@RequestBody Map<String, String> body,
                                    HttpServletRequest req, HttpServletResponse res) {
        String credential = body.get("credential");
        GoogleIdToken token = null;
        try {
            if (credential != null) token = googleVerifier.verify(credential);
        } catch (Exception e) {
            System.err.println("No se pudo verificar el token de Google: " + e.getMessage());
        }

        if (token == null || !Boolean.TRUE.equals(token.getPayload().getEmailVerified())) {
            return ResponseEntity.status(401).body(Map.of("error", "No se pudo verificar la cuenta de Google."));
        }

        Usuario usuario = usuarioRepository.findByEmailIgnoreCase(token.getPayload().getEmail()).orElse(null);
        if (usuario == null) {
            return ResponseEntity.status(403)
                    .body(Map.of("error", "Este correo no se encuentra registrado en el sistema SÃO."));
        }

        // Si tenía una invitación pendiente, Google ya comprobó que el correo es suyo: se activa.
        if (!usuario.isActivo() && usuario.getTokenInvitacion() != null) {
            usuario.setActivo(true);
            usuario.setTokenInvitacion(null);
            usuarioRepository.save(usuario);
        }
        if (!usuario.isActivo()) {
            return ResponseEntity.status(403).body(Map.of("error", "La cuenta no está activa."));
        }

        return ResponseEntity.ok(iniciarSesion(usuario, req, res));
    }

    // ---------- Sesión actual (para recuperar la sesión al recargar la página) ----------
    @GetMapping("/me")
    public ResponseEntity<?> me(Authentication auth) {
        if (auth == null) return ResponseEntity.status(401).build();
        Usuario u = usuarioRepository.findByEmailIgnoreCase(auth.getName()).orElse(null);
        if (u == null || !u.isActivo()) return ResponseEntity.status(401).build();
        return ResponseEntity.ok(datosSesion(u));
    }

    // ---------- Cerrar sesión ----------
    @PostMapping("/logout")
    public ResponseEntity<?> logout(HttpServletRequest req) {
        var session = req.getSession(false);
        if (session != null) session.invalidate();
        SecurityContextHolder.clearContext();
        return ResponseEntity.ok(Map.of("mensaje", "Sesión cerrada"));
    }

    // ---------- Auxiliares ----------
    private boolean passwordCorrecta(Usuario u, String password) {
        String guardada = u.getPassword();
        if (guardada == null || guardada.isEmpty()) return false;

        if (guardada.startsWith("$2")) {           // ya está cifrada con BCrypt
            return encoder.matches(password, guardada);
        }
        if (guardada.equals(password)) {           // contraseña vieja en texto plano: se migra al primer login
            u.setPassword(encoder.encode(password));
            usuarioRepository.save(u);
            return true;
        }
        return false;
    }

    private Map<String, Object> iniciarSesion(Usuario u, HttpServletRequest req, HttpServletResponse res) {
        if (req.getSession(false) != null) req.changeSessionId(); // evita fijación de sesión

        var auth = UsernamePasswordAuthenticationToken.authenticated(
                u.getEmail(), null,
                List.of(new SimpleGrantedAuthority(u.isEsAdmin() ? "ROLE_ADMIN" : "ROLE_USER")));
        SecurityContext ctx = SecurityContextHolder.createEmptyContext();
        ctx.setAuthentication(auth);
        SecurityContextHolder.setContext(ctx);
        contextRepository.saveContext(ctx, req, res);

        return datosSesion(u);
    }

    private Map<String, Object> datosSesion(Usuario u) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("email", u.getEmail());
        m.put("username", u.getUsername());
        m.put("esAdmin", u.isEsAdmin());
        m.put("localesPermitidos", u.getLocalesPermitidos() == null ? List.of() : new ArrayList<>(u.getLocalesPermitidos()));
        return m;
    }
}