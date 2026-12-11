package biohealthy.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import biohealthy.models.PacienteForm;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CajaDatabaseTest {
    @TempDir
    Path carpeta;
    CajaDatabase caja;
    ClinicaDatabase clinica;

    @BeforeEach
    void preparar() throws Exception {
        clinica = new ClinicaDatabase(carpeta.resolve("caja.db"));
        caja = new CajaDatabase(clinica);
    }

    @Test
    void confirmaCierreYBloqueaCobrosPosteriores() throws Exception {
        PacienteForm form = new PacienteForm();
        form.setNombre("Paciente de prueba");
        form.setTelefono("6621234567");
        long paciente = clinica.crearPaciente(form);
        LocalDate dia = LocalDate.now();

        assertFalse(caja.diaCerrado(dia));
        long primerCobro = caja.registrar(0, paciente, 1, dia.atTime(12, 0), List.of(),
                new Cobros.Calculo(0, 0, 0, 0), "usuario");
        assertTrue(primerCobro > 0);
        assertTrue(caja.cerrarDia(dia, LocalDateTime.now(), "usuario"));
        assertFalse(caja.cerrarDia(dia, LocalDateTime.now(), "otro usuario"));
        assertNotNull(caja.cierre(dia));
        assertEquals(-2, caja.registrar(0, paciente, 1, dia.atTime(13, 0), List.of(),
                new Cobros.Calculo(0, 0, 0, 0), "usuario"));
        assertTrue(caja.desbloquearDia(dia));
        assertFalse(caja.diaCerrado(dia));
        assertFalse(caja.desbloquearDia(dia));
    }
}
