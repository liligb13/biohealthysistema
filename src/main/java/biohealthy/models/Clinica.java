package biohealthy.models;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

public final class Clinica {
    public static final ZoneId ZONA = ZoneId.of("America/Hermosillo");
    private static final LocalTime PRIMERA = LocalTime.of(8, 0);
    private static final LocalTime ULTIMA = LocalTime.of(19, 30);

    private Clinica() {
    }

    public static LocalDate hoy() {
        return LocalDate.now(ZONA);
    }

    public static List<LocalTime> horas() {
        List<LocalTime> horas = new ArrayList<>();
        for (LocalTime hora = PRIMERA; !hora.isAfter(ULTIMA); hora = hora.plusMinutes(30)) {
            horas.add(hora);
        }
        return horas;
    }

    public static LocalDate lunesDe(LocalDate fecha) {
        return fecha.minusDays(fecha.getDayOfWeek().getValue() - 1L);
    }
}
