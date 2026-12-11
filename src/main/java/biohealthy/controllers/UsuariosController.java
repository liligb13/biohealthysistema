package biohealthy.controllers;

import biohealthy.models.Permission;
import biohealthy.services.AuthDatabase;
import biohealthy.services.AuthDatabase.UserRow;
import jakarta.servlet.http.HttpServletRequest;
import java.sql.SQLException;
import java.util.List;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class UsuariosController {
    private static final List<String> ROLES_RESPONSABLE = List.of("RESPONSABLE", "MEDICO", "ENFERMERA");
    private static final List<String> ROLES_ADMIN = List.of("RESPONSABLE", "MEDICO", "ENFERMERA", "ADMIN");

    private final AuthDatabase auth;

    public UsuariosController(AuthDatabase auth) {
        this.auth = auth;
    }

    private static boolean esAdmin(Authentication a) {
        return a.getAuthorities().stream().anyMatch(g -> g.getAuthority().equals(Permission.VER_AUDITORIA.name()));
    }

    private boolean puedeTocar(Authentication a, UserRow objetivo) {
        return (esAdmin(a) || !"ADMIN".equals(objetivo.userType())) && !objetivo.username().equalsIgnoreCase(a.getName());
    }

    @GetMapping("/admin/usuarios")
    public String lista(Authentication a, Model model) throws SQLException {
        List<UserRow> usuarios = auth.listUsers();
        model.addAttribute("usuarios", usuarios);
        model.addAttribute("roles", esAdmin(a) ? ROLES_ADMIN : ROLES_RESPONSABLE);
        model.addAttribute("yo", a.getName());
        model.addAttribute("admin", esAdmin(a));
        model.addAttribute("activo", "usuarios");
        return "usuarios";
    }

    @PostMapping("/admin/usuarios")
    public String crear(@RequestParam String usuario, @RequestParam String correo, @RequestParam String rol,
            @RequestParam String contrasena, Authentication a, HttpServletRequest request, RedirectAttributes flash)
            throws SQLException {
        if (!(esAdmin(a) ? ROLES_ADMIN : ROLES_RESPONSABLE).contains(rol)) {
            flash.addFlashAttribute("error", "Ese tipo de cuenta no lo puedes crear.");
            return "redirect:/admin/usuarios";
        }
        try {
            auth.createUser(usuario, correo, rol, contrasena.toCharArray());
            auth.audit("USER_CREATED_UI", a.getName(), request.getRemoteAddr(), usuario.trim() + " tipo=" + rol);
            flash.addFlashAttribute("ok", "Cuenta creada. Dile a " + usuario.trim() + " que entre con esa contraseña: "
                    + "la primera vez le aparecerá un código QR para Google Authenticator.");
        } catch (IllegalArgumentException e) {
            flash.addFlashAttribute("error", e.getMessage());
        } catch (SQLException e) {
            if (e.getMessage() != null && e.getMessage().contains("UNIQUE")) {
                flash.addFlashAttribute("error", "Ya existe una cuenta con ese usuario o ese correo.");
            } else {
                throw e;
            }
        }
        return "redirect:/admin/usuarios";
    }

    @PostMapping("/admin/usuarios/{id}/estado")
    public String estado(@PathVariable long id, @RequestParam boolean activar, Authentication a,
            HttpServletRequest request, RedirectAttributes flash) throws SQLException {
        UserRow objetivo = auth.findUser(id).orElse(null);
        if (objetivo == null || !puedeTocar(a, objetivo)) {
            flash.addFlashAttribute("error", "No puedes cambiar esa cuenta.");
            return "redirect:/admin/usuarios";
        }
        auth.setEnabled(id, activar);
        auth.audit(activar ? "USER_ENABLED" : "USER_DISABLED", a.getName(), request.getRemoteAddr(), objetivo.username());
        flash.addFlashAttribute("ok", activar ? "Cuenta activada." : "Cuenta desactivada: ya no puede entrar.");
        return "redirect:/admin/usuarios";
    }

    @PostMapping("/admin/usuarios/{id}/reiniciar-2fa")
    public String reiniciar(@PathVariable long id, Authentication a, HttpServletRequest request,
            RedirectAttributes flash) throws SQLException {
        UserRow objetivo = auth.findUser(id).orElse(null);
        if (objetivo == null || !puedeTocar(a, objetivo)) {
            flash.addFlashAttribute("error", "No puedes cambiar esa cuenta.");
            return "redirect:/admin/usuarios";
        }
        auth.resetTotp(objetivo.username());
        auth.audit("TOTP_RESET_UI", a.getName(), request.getRemoteAddr(), objetivo.username());
        flash.addFlashAttribute("ok", "Listo. La próxima vez que " + objetivo.username()
                + " entre, verá un QR nuevo para Google Authenticator.");
        return "redirect:/admin/usuarios";
    }

    @PostMapping("/admin/usuarios/{id}/restablecer-contrasena")
    public String restablecerContrasena(@PathVariable long id, @RequestParam String contrasena, Authentication a,
            HttpServletRequest request, RedirectAttributes flash) throws SQLException {
        UserRow objetivo = auth.findUser(id).orElse(null);
        if (objetivo == null || !puedeTocar(a, objetivo)) {
            flash.addFlashAttribute("error", "No puedes cambiar esa cuenta.");
            return "redirect:/admin/usuarios";
        }
        try {
            auth.resetPassword(id, contrasena.toCharArray());
            auth.audit("PASSWORD_RESET_UI", a.getName(), request.getRemoteAddr(), objetivo.username());
            flash.addFlashAttribute("ok", "Contraseña temporal asignada a " + objetivo.username()
                    + ". La persona deberá cambiarla al entrar.");
        } catch (IllegalArgumentException e) {
            flash.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/admin/usuarios";
    }
}
