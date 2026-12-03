package biohealthy.controllers;

import biohealthy.models.Clinica;
import biohealthy.models.Cita;
import biohealthy.services.CajaDatabase;
import biohealthy.services.ClinicaDatabase;
import biohealthy.services.Corte;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.format.TextStyle;
import java.util.Locale;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

/** Pantalla de inicio después de entrar: saludo, atajos grandes y las citas de hoy. */
@Controller
public class InicioController {
    private final ClinicaDatabase clinica;
    private final CajaDatabase caja;

    public InicioController(ClinicaDatabase clinica, CajaDatabase caja) {
        this.clinica = clinica;
        this.caja = caja;
    }

    @GetMapping("/app")
    public String inicio(Authentication authentication, Model model) throws SQLException {
        LocalDate hoy = Clinica.hoy();
        int hora = java.time.LocalTime.now(Clinica.ZONA).getHour();
        model.addAttribute("saludo", hora < 12 ? "Buenos días" : hora < 20 ? "Buenas tardes" : "Buenas noches");
        model.addAttribute("fechaHoy", hoy.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.of("es", "MX"))
                + " " + hoy.getDayOfMonth() + " de " + hoy.getMonth().getDisplayName(TextStyle.FULL, Locale.of("es", "MX")));
        model.addAttribute("activo", "inicio");
        boolean puedeAgenda = authentication.getAuthorities().stream()
                .anyMatch(g -> g.getAuthority().equals("GESTIONAR_CITAS"));
        if (puedeAgenda) {
            java.util.List<Cita> citasHoy = clinica.citasDelDia(hoy);
            model.addAttribute("citasHoy", citasHoy);
            java.time.LocalTime ahora = java.time.LocalTime.now(Clinica.ZONA);
            model.addAttribute("proxima", citasHoy.stream().filter(c -> !c.hora().isBefore(ahora)).findFirst().orElse(null));
            boolean puedeCaja = authentication.getAuthorities().stream()
                    .anyMatch(g -> g.getAuthority().equals("ADMINISTRAR_CLINICA"));
            if (puedeCaja) {
                java.util.Set<Long> cobradas = caja.citasCobradas();
                model.addAttribute("porCobrar", citasHoy.stream().filter(c -> !cobradas.contains(c.id())).count());
                model.addAttribute("cobradoHoy", Corte.de(caja.cobrosEntre(hoy, hoy.plusDays(1), 0)).totalTexto());
            }
        }
        return "dashboard";
    }
}
