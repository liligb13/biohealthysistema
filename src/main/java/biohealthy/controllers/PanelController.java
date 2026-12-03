package biohealthy.controllers;

import biohealthy.services.AuthDatabase;
import java.sql.SQLException;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

/** Pantallas protegidas por permiso (ver WebSecurityConfig). Las de expedientes y citas son marcadores de posición. */
@Controller
public class PanelController {
    private final AuthDatabase authDatabase;

    public PanelController(AuthDatabase authDatabase) {
        this.authDatabase = authDatabase;
    }

    @GetMapping("/admin/auditoria")
    public String auditoria(Model model) throws SQLException {
        model.addAttribute("entries", authDatabase.recentAudit(100));
        model.addAttribute("activo", "auditoria");
        return "auditoria";
    }

    @GetMapping("/expedientes")
    public String expedientes(Model model) {
        model.addAttribute("activo", "expedientes");
        model.addAttribute("title", "Expedientes clínicos");
        model.addAttribute("message", "Historia clínica y notas de evolución por médico.");
        model.addAttribute("items", java.util.List.of("Historia clínica (BH-F04)", "Nota de evolución (BH-F05)",
                "Hoja de enfermería (BH-F06 / BH-F12)"));
        return "seccion";
    }

    @GetMapping("/enfermeria")
    public String enfermeria(Model model) {
        model.addAttribute("activo", "enfermeria");
        model.addAttribute("title", "Enfermería");
        model.addAttribute("message", "Este módulo se está construyendo.");
        model.addAttribute("items", java.util.List.of("Hoja de enfermería", "Bitácora de ozono mayor",
                "Bitácora de ozono menor", "Bitácora de signos vitales"));
        return "seccion";
    }

    @GetMapping("/almacen")
    public String almacen(Model model) {
        model.addAttribute("activo", "almacen");
        model.addAttribute("title", "Almacén");
        model.addAttribute("message", "Este módulo se está construyendo.");
        model.addAttribute("items", java.util.List.of("Inventario por tratamiento",
                "Descuento automático al registrar un tratamiento", "Entradas y salidas de material"));
        return "seccion";
    }

    @GetMapping("/recepcion")
    public String recepcion() {
        return "redirect:/agenda";
    }
}
