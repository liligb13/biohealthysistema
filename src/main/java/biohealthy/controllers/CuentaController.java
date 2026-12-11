package biohealthy.controllers;

import biohealthy.services.AuthDatabase;
import jakarta.servlet.http.HttpServletRequest;
import java.sql.SQLException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class CuentaController {
    private final AuthDatabase auth;

    public CuentaController(AuthDatabase auth) {
        this.auth = auth;
    }

    @GetMapping("/perfil/contrasena")
    public String formulario(Model model) {
        model.addAttribute("activo", "perfil");
        return "contrasena";
    }

    @PostMapping("/perfil/contrasena")
    public String cambiar(@RequestParam String actual, @RequestParam String nueva,
            @RequestParam String confirmacion, Authentication authentication, HttpServletRequest request,
            Model model, RedirectAttributes flash) throws SQLException {
        if (!nueva.equals(confirmacion)) {
            model.addAttribute("error", "Escribe la misma contraseña nueva en ambos campos.");
            model.addAttribute("activo", "perfil");
            return "contrasena";
        }
        AuthDatabase.PasswordCheck check = auth.verifyPassword(authentication.getName(), actual.toCharArray());
        if (check.result() != AuthDatabase.Result.SUCCESS) {
            auth.audit("PASSWORD_CHANGE_FAILED", authentication.getName(), request.getRemoteAddr(), "");
            model.addAttribute("error", "La contraseña actual no es correcta.");
            model.addAttribute("activo", "perfil");
            return "contrasena";
        }
        try {
            auth.changePassword(check.user().id(), nueva.toCharArray());
        } catch (IllegalArgumentException exception) {
            model.addAttribute("error", exception.getMessage());
            model.addAttribute("activo", "perfil");
            return "contrasena";
        }
        auth.audit("PASSWORD_CHANGED", authentication.getName(), request.getRemoteAddr(), "por el usuario");
        flash.addFlashAttribute("ok", "Tu contraseña fue cambiada.");
        return "redirect:/app";
    }
}
