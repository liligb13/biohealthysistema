package biohealthy.controllers;

import biohealthy.models.Permission;
import biohealthy.models.Roles;
import biohealthy.services.AuthDatabase;
import biohealthy.services.AuthDatabase.PendingUser;
import biohealthy.services.QrCodes;
import biohealthy.services.Totp;
import biohealthy.services.TurnstileVerifier;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * Inicio de sesión en DOS pantallas (como GitHub):
 * 1) /login            usuario + contraseña + captcha de Cloudflare.
 * 2) /login/verificar  código de 6 dígitos del autenticador. Si la cuenta aún no lo ha configurado,
 *                      antes pasa por /login/configurar-2fa, que muestra el QR y la clave.
 * Entre ambos pasos la sesión NO tiene ningún permiso: solo guarda quién pasó el paso 1, por 5 minutos.
 */
@Controller
public class LoginController {
    private static final String PENDING_USER = "pending.user";
    private static final String PENDING_EXPIRES = "pending.expires";
    private static final long PENDING_MILLIS = 10 * 60 * 1000L;
    private static final String ISSUER = "BioHealthy";

    private final AuthDatabase authDatabase;
    private final TurnstileVerifier turnstileVerifier;
    private final SecurityContextRepository securityContextRepository;
    private final String turnstileSiteKey;

    public LoginController(
            AuthDatabase authDatabase,
            TurnstileVerifier turnstileVerifier,
            SecurityContextRepository securityContextRepository,
            @Value("${app.turnstile.site-key:}") String turnstileSiteKey) {
        this.authDatabase = authDatabase;
        this.turnstileVerifier = turnstileVerifier;
        this.securityContextRepository = securityContextRepository;
        this.turnstileSiteKey = turnstileSiteKey.trim();
    }

    @GetMapping("/")
    public String home() {
        return "redirect:/app";
    }

    // ------------------------------------------------------------------ Paso 1: usuario + contraseña + captcha

    @GetMapping("/login")
    public String login(
            @RequestParam(name = "forgotPassword", defaultValue = "false") boolean forgotPassword,
            @RequestParam(name = "expired", defaultValue = "false") boolean expired,
            @RequestParam(name = "cancelar", defaultValue = "false") boolean cancel,
            HttpServletRequest request,
            Model model) {
        // OJO: solo se cancela la verificación a medias cuando el usuario pulsa "Volver" (?cancelar=true).
        // Cualquier otra visita a /login (por ejemplo el navegador pidiendo el favicon, que Spring Security
        // redirige aquí) NO debe borrarla, o el código nunca llega a validarse.
        if (cancel) {
            clearPending(request.getSession(false));
        }
        addLoginConfiguration(model);
        if (forgotPassword) {
            model.addAttribute("notice",
                    "Contacta al administrador del sistema para restablecer tu contraseña.");
        }
        if (expired) {
            model.addAttribute("notice", "La verificación caducó. Inicia sesión de nuevo.");
        }
        return "login";
    }

    @PostMapping("/login")
    public String authenticate(
            @RequestParam(required = false) String identifier,
            @RequestParam(required = false) String password,
            @RequestParam(name = "cf-turnstile-response", required = false) String captchaToken,
            HttpServletRequest request,
            Model model) {
        if (identifier == null || identifier.isBlank() || identifier.length() > 254
                || password == null || password.isEmpty() || password.length() > 128) {
            model.addAttribute("error", "Revisa los datos ingresados.");
            addLoginConfiguration(model);
            return "login";
        }

        String ip = request.getRemoteAddr();
        TurnstileVerifier.Verification verification = turnstileVerifier.verify(captchaToken, ip);
        if (verification != TurnstileVerifier.Verification.VERIFIED) {
            audit("CAPTCHA_FAILED", identifier, ip, verification.name());
            model.addAttribute("error", switch (verification) {
                case NOT_CONFIGURED -> "El captcha de Cloudflare no está configurado. Configura las claves del sitio y del servidor.";
                case SERVICE_ERROR -> "No se pudo contactar a Cloudflare para verificar el captcha. Inténtalo más tarde.";
                default -> "Completa la verificación de Cloudflare e inténtalo de nuevo.";
            });
            addLoginConfiguration(model);
            return "login";
        }

        char[] passwordChars = password.toCharArray();
        try {
            AuthDatabase.PasswordCheck check = authDatabase.verifyPassword(identifier.trim(), passwordChars);
            audit(switch (check.result()) {
                case SUCCESS -> "PASSWORD_OK";
                case LOCKED -> "LOGIN_LOCKED";
                default -> "LOGIN_FAILED";
            }, identifier, ip, "");
            if (check.result() != AuthDatabase.Result.SUCCESS) {
                model.addAttribute("error", check.result() == AuthDatabase.Result.LOCKED
                        ? "Acceso temporalmente bloqueado. Espera 15 minutos antes de volver a intentarlo."
                        : "No se pudieron validar los datos. Revisa usuario y contraseña.");
                addLoginConfiguration(model);
                return "login";
            }

            // Primer factor correcto: se guarda SOLO quién es, sin ningún permiso, y se pide el código.
            HttpSession session = request.getSession(true);
            request.changeSessionId();
            session.setAttribute(PENDING_USER, check.user());
            session.setAttribute(PENDING_EXPIRES, System.currentTimeMillis() + PENDING_MILLIS);
            return authDatabase.enrollmentSecret(check.user().id()) != null
                    ? "redirect:/login/configurar-2fa"
                    : "redirect:/login/verificar";
        } catch (SQLException exception) {
            throw new IllegalStateException("No se pudo consultar la base de datos de autenticación.", exception);
        } finally {
            Arrays.fill(passwordChars, '\0');
        }
    }

    // ------------------------------------------------------------------ Paso 2: código del autenticador

    /** Primera vez: muestra el QR y la clave para registrar BioHealthy en Google Authenticator. */
    @GetMapping("/login/configurar-2fa")
    public String setup(HttpServletRequest request, Model model) throws SQLException {
        PendingUser user = pending(request);
        if (user == null) {
            return "redirect:/login?expired=true";
        }
        String secret = authDatabase.enrollmentSecret(user.id());
        if (secret == null) {
            return "redirect:/login/verificar";
        }
        addSetupModel(model, user, secret);
        return "configurar-2fa";
    }

    /** Siguientes veces: solo pide el código de 6 dígitos. */
    @GetMapping("/login/verificar")
    public String verify(HttpServletRequest request, Model model) throws SQLException {
        PendingUser user = pending(request);
        if (user == null) {
            return "redirect:/login?expired=true";
        }
        if (authDatabase.enrollmentSecret(user.id()) != null) {
            return "redirect:/login/configurar-2fa";
        }
        model.addAttribute("username", user.username());
        return "verificar";
    }

    @PostMapping("/login/verificar")
    public String verifyCode(
            @RequestParam(required = false) String code,
            HttpServletRequest request,
            HttpServletResponse response,
            Model model) throws SQLException {
        HttpSession session = request.getSession(false);
        PendingUser user = pending(request);
        if (user == null) {
            return "redirect:/login?expired=true";
        }

        String ip = request.getRemoteAddr();
        String enrollment = authDatabase.enrollmentSecret(user.id());
        AuthDatabase.Result result = AuthDatabase.Result.INVALID;
        boolean wellFormed = code != null && code.trim().matches("\\d{6}");
        if (wellFormed) {
            result = authDatabase.verifySecondFactor(user.id(), code.trim());
        }

        if (result == AuthDatabase.Result.SUCCESS) {
            audit(enrollment != null ? "TOTP_ENROLLED" : "SECOND_FACTOR_OK", user.username(), ip, "");
            audit("LOGIN_SUCCESS", user.username(), ip, "");
            completeLogin(user, request, response);
            return "redirect:/app";
        }

        if (wellFormed) {
            audit(result == AuthDatabase.Result.LOCKED ? "LOGIN_LOCKED" : "SECOND_FACTOR_FAILED",
                    user.username(), ip, "");
        }
        // Un código incorrecto NO saca al usuario de la pantalla: se queda aquí, ve el aviso y puede reintentar.
        session.setAttribute(PENDING_EXPIRES, System.currentTimeMillis() + PENDING_MILLIS);
        if (result == AuthDatabase.Result.LOCKED) {
            model.addAttribute("error",
                    "Demasiados intentos fallidos. Espera 15 minutos antes de volver a intentarlo.");
        } else {
            model.addAttribute("error", wellFormed
                    ? "Código incorrecto o ya usado. Espera a que cambie el código en tu app (cada 30 segundos) y escríbelo de nuevo. Con 5 intentos fallidos se bloquea 15 minutos."
                    : "El código del autenticador tiene 6 dígitos.");
        }
        if (enrollment != null) {
            addSetupModel(model, user, enrollment);
            return "configurar-2fa";
        }
        model.addAttribute("username", user.username());
        return "verificar";
    }

    // ------------------------------------------------------------------ Apoyo

    private void completeLogin(PendingUser user, HttpServletRequest request, HttpServletResponse response) {
        clearPending(request.getSession(false));
        request.getSession(true);
        request.changeSessionId();
        List<SimpleGrantedAuthority> authorities = new ArrayList<>();
        authorities.add(new SimpleGrantedAuthority("ROLE_" + user.userType()));
        for (Permission permission : Roles.permissionsOf(user.userType())) {
            authorities.add(new SimpleGrantedAuthority(permission.name()));
        }
        Authentication authentication = UsernamePasswordAuthenticationToken.authenticated(
                user.username(), null, authorities);
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);
        securityContextRepository.saveContext(context, request, response);
    }

    /** Quién pasó el paso 1 (y sigue dentro de los 5 minutos), o null. */
    private PendingUser pending(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        String reason;
        if (session == null) {
            reason = "sin-sesion (el navegador no mandó la cookie de sesión o el servidor se reinició)";
        } else {
            Object user = session.getAttribute(PENDING_USER);
            Object expires = session.getAttribute(PENDING_EXPIRES);
            if (user instanceof PendingUser pendingUser && expires instanceof Long deadline) {
                if (deadline > System.currentTimeMillis()) {
                    return pendingUser;
                }
                reason = "caducó (pasaron más de 10 minutos)";
            } else {
                reason = "sin-pendiente (la sesión existe pero no tiene la verificación en curso)";
            }
            clearPending(session);
        }
        audit("PENDING_LOST", "desconocido", request.getRemoteAddr(), reason);
        return null;
    }

    private static void clearPending(HttpSession session) {
        if (session != null) {
            session.removeAttribute(PENDING_USER);
            session.removeAttribute(PENDING_EXPIRES);
        }
    }

    private void addSetupModel(Model model, PendingUser user, String secret) {
        model.addAttribute("username", user.username());
        model.addAttribute("qrSvg", QrCodes.svg(Totp.otpauthUri(ISSUER, user.username(), secret)));
        model.addAttribute("secretGrouped", secret.replaceAll("(.{4})(?=.)", "$1 "));
    }

    private void audit(String event, String username, String ip, String detail) {
        try {
            authDatabase.audit(event, username.trim(), ip, detail);
        } catch (SQLException exception) {
            throw new IllegalStateException("No se pudo escribir en el registro de auditoría.", exception);
        }
    }

    private void addLoginConfiguration(Model model) {
        model.addAttribute("siteKey", turnstileSiteKey);
        boolean siteKeyConfigured = !turnstileSiteKey.isEmpty();
        model.addAttribute("siteKeyConfigured", siteKeyConfigured);
        model.addAttribute("captchaConfigured", siteKeyConfigured && turnstileVerifier.isConfigured());
    }
}
