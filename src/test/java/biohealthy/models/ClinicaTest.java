package biohealthy.models;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import org.junit.jupiter.api.Test;

class ClinicaTest {
    @Test
    void horarioEntreSemanaTieneDescanso() {
        List<LocalTime> horas = Clinica.horas(LocalDate.of(2026, 12, 14));

        assertTrue(horas.contains(LocalTime.of(9, 0)));
        assertTrue(horas.contains(LocalTime.of(12, 30)));
        assertTrue(horas.contains(LocalTime.of(15, 0)));
        assertTrue(horas.contains(LocalTime.of(19, 0)));
        assertFalse(horas.contains(LocalTime.of(8, 0)));
        assertFalse(horas.contains(LocalTime.of(13, 0)));
        assertFalse(horas.contains(LocalTime.of(14, 30)));
        assertFalse(horas.contains(LocalTime.of(19, 30)));
    }

    @Test
    void sabadoCierraALasTresYMedia() {
        List<LocalTime> horas = Clinica.horas(LocalDate.of(2026, 12, 19));

        assertTrue(horas.contains(LocalTime.of(9, 0)));
        assertTrue(horas.contains(LocalTime.of(15, 30)));
        assertFalse(horas.contains(LocalTime.of(16, 0)));
    }

    @Test
    void domingoNoTieneHorario() {
        assertTrue(Clinica.horas(LocalDate.of(2026, 12, 20)).isEmpty());
    }

    @Test
    void soloRechazaFechasAnterioresAHoy() {
        LocalDate hoy = Clinica.hoy();

        assertTrue(Clinica.fechaPasada(hoy.minusDays(1)));
        assertFalse(Clinica.fechaPasada(hoy));
        assertFalse(Clinica.fechaPasada(hoy.plusDays(1)));
    }
}
