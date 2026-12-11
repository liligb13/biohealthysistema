package biohealthy.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import biohealthy.models.PacienteForm;
import java.nio.file.Path;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class EnfermeriaDatabaseTest {
    @TempDir
    Path tempDirectory;

    @Test
    void savesAndListsNursingRecordForPatient() throws Exception {
        ClinicaDatabase clinica = new ClinicaDatabase(tempDirectory.resolve("biohealthy.db"));
        PacienteForm paciente = new PacienteForm();
        paciente.setNombre("Paciente Prueba");
        paciente.setTelefono("5551234567");
        long pacienteId = clinica.crearPaciente(paciente);
        EnfermeriaDatabase enfermeria = new EnfermeriaDatabase(clinica);

        long id = enfermeria.registrar(pacienteId, LocalDateTime.of(2026, 12, 11, 9, 30),
                68.5, 36.7, 72, 98, 90.0, "120/80", "Ozono menor", "Sin novedades", "enfermera");

        EnfermeriaDatabase.Registro registro = enfermeria.recientes(pacienteId, 10).get(0);
        assertEquals(id, registro.id());
        assertEquals("Paciente Prueba", registro.paciente());
        assertEquals(98, registro.saturacionOxigeno());
        assertEquals("Ozono menor", registro.tratamiento());
        assertNotNull(registro.fechaHora());
    }
}
