package biohealthy.controllers;

import biohealthy.services.AuthDatabase;
import java.sql.SQLException;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class PanelController {
    private final AuthDatabase authDatabase;

    public PanelController(AuthDatabase authDatabase) {
        this.authDatabase = authDatabase;
    }

    @GetMapping("/admin/auditoria")
    public String auditoria(Model model) throws SQLException {
        model.addAttribute("entries", authDatabase.recentAudit(100));
        return "auditoria";
    }

    @GetMapping("/expedientes")
    public String expedientes(Model model) {
        model.addAttribute("title", "Expedientes clínicos");
        model.addAttribute("message", "Aquí se construirá el expediente médico. Solo el personal médico llega a esta pantalla.");
        return "seccion";
    }

    @GetMapping("/recepcion")
    public String recepcion(Model model) {
        model.addAttribute("title", "Recepción y citas");
        model.addAttribute("message", "Aquí se gestionarán las citas. Recepción no tiene acceso a datos clínicos.");
        return "seccion";
    }
}
