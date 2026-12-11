package biohealthy.controllers;

import biohealthy.models.Permission;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;
@ControllerAdvice
public class NavegacionAdvice {
    private static boolean tiene(Authentication a, Permission permiso) {
        return a != null && a.getAuthorities().stream().anyMatch(g -> g.getAuthority().equals(permiso.name()));
    }

    private static boolean logueado(Authentication a) {
        return a != null && a.isAuthenticated() && !(a instanceof AnonymousAuthenticationToken);
    }

    @ModelAttribute("navUsuario")
    String usuario(Authentication a) {
        return logueado(a) ? a.getName() : "";
    }

    @ModelAttribute("puedeAgenda")
    boolean puedeAgenda(Authentication a) {
        return logueado(a) && tiene(a, Permission.GESTIONAR_CITAS);
    }

    @ModelAttribute("puedeClinico")
    boolean puedeClinico(Authentication a) {
        return logueado(a) && tiene(a, Permission.VER_EXPEDIENTE_CLINICO);
    }

    @ModelAttribute("puedeEscribirHistoria")
    boolean puedeEscribirHistoria(Authentication a) {
        return logueado(a) && tiene(a, Permission.ESCRIBIR_HISTORIA_CLINICA);
    }

    @ModelAttribute("puedeRecetas")
    boolean puedeRecetas(Authentication a) {
        return logueado(a) && tiene(a, Permission.GESTIONAR_RECETAS);
    }

    @ModelAttribute("puedeAuditoria")
    boolean puedeAuditoria(Authentication a) {
        return logueado(a) && tiene(a, Permission.VER_AUDITORIA);
    }

    @ModelAttribute("puedeClinica")
    boolean puedeClinica(Authentication a) {
        return logueado(a) && tiene(a, Permission.ADMINISTRAR_CLINICA);
    }

    @ModelAttribute("puedeUsuarios")
    boolean puedeUsuarios(Authentication a) {
        return logueado(a) && tiene(a, Permission.ADMINISTRAR_USUARIOS);
    }

    @ModelAttribute("puedeMedico")
    boolean puedeMedico(Authentication a) {
        return logueado(a) && (tiene(a, Permission.GESTIONAR_CITAS) || tiene(a, Permission.VER_EXPEDIENTE_CLINICO));
    }

    @ModelAttribute("puedeEnfermeria")
    boolean puedeEnfermeria(Authentication a) {
        return logueado(a) && (tiene(a, Permission.REGISTRAR_ENFERMERIA) || tiene(a, Permission.VER_ENFERMERIA));
    }

    @ModelAttribute("puedeRegistrarEnfermeria")
    boolean puedeRegistrarEnfermeria(Authentication a) {
        return logueado(a) && tiene(a, Permission.REGISTRAR_ENFERMERIA);
    }

    @ModelAttribute("puedeAlmacen")
    boolean puedeAlmacen(Authentication a) {
        return logueado(a) && tiene(a, Permission.GESTIONAR_INVENTARIO);
    }

    @ModelAttribute("navRol")
    String rol(Authentication a) {
        if (!logueado(a)) {
            return "";
        }
        return a.getAuthorities().stream().map(g -> g.getAuthority()).filter(n -> n.startsWith("ROLE_"))
                .findFirst().map(n -> switch (n) {
                    case "ROLE_RESPONSABLE" -> "Responsable";
                    case "ROLE_MEDICO" -> "Médico";
                    case "ROLE_ENFERMERA" -> "Enfermería";
                    case "ROLE_ADMIN" -> "Soporte técnico";
                    default -> "Usuario";
                }).orElse("Usuario");
    }

    @ModelAttribute("navModulo")
    String modulo(HttpServletRequest req) {
        String u = req.getRequestURI();
        if (u.equals("/app")) return "inicio";
        if (u.contains("corte") || u.contains("comisiones") || u.contains("reporte")) return "reportes";
        if (u.startsWith("/caja")) return "pos";
        if (u.startsWith("/agenda") || u.startsWith("/pacientes") || u.startsWith("/expedientes")
                || u.startsWith("/recepcion")) return "medico";
        if (u.startsWith("/enfermeria")) return "enfermeria";
        if (u.startsWith("/almacen")) return "almacen";
        return "admin";
    }
}
