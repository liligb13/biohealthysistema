package biohealthy.models;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

public final class Clinica {
    public static final ZoneId ZONA = ZoneId.of("America/Hermosillo");
    private static final LocalTime APERTURA = LocalTime.of(9, 0);
    private static final LocalTime CIERRE_SEMANA = LocalTime.of(19, 0);
    private static final LocalTime CIERRE_SABADO = LocalTime.of(15, 30);
    private static final LocalTime INICIO_DESCANSO = LocalTime.of(13, 0);
    private static final LocalTime FIN_DESCANSO = LocalTime.of(15, 0);

    private Clinica() {
    }

    public static LocalDate hoy() {
        return LocalDate.now(ZONA);
    }

    public static boolean fechaPasada(LocalDate fecha) {
        return fecha != null && fecha.isBefore(hoy());
    }

    public static List<LocalTime> horas() {
        return horasEntre(APERTURA, CIERRE_SEMANA);
    }

    public static List<LocalTime> horas(LocalDate fecha) {
        if (fecha == null || fecha.getDayOfWeek().getValue() == 7) {
            return List.of();
        }

        LocalTime cierre = fecha.getDayOfWeek().getValue() == 6 ? CIERRE_SABADO : CIERRE_SEMANA;
        List<LocalTime> horas = horasEntre(APERTURA, cierre);
        if (fecha.getDayOfWeek().getValue() < 6) {
            horas.removeIf(hora -> !hora.isBefore(INICIO_DESCANSO) && hora.isBefore(FIN_DESCANSO));
        }
        return horas;
    }

    private static List<LocalTime> horasEntre(LocalTime primera, LocalTime ultima) {
        List<LocalTime> horas = new ArrayList<>();
        for (LocalTime hora = primera; !hora.isAfter(ultima); hora = hora.plusMinutes(30)) {
            horas.add(hora);
        }
        return horas;
    }

    public static LocalDate lunesDe(LocalDate fecha) {
        return fecha.minusDays(fecha.getDayOfWeek().getValue() - 1L);
    }
}
