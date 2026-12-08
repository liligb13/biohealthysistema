package biohealthy.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import biohealthy.models.PacienteForm;
import java.nio.file.Path;
import java.time.LocalDate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RecetaDatabaseTest {
    @TempDir
    Path carpeta;
    ClinicaDatabase clinica;
    RecetaDatabase recetas;

    @BeforeEach
    void preparar() throws Exception {
        clinica = new ClinicaDatabase(carpeta.resolve("recetas.db"));
        recetas = new RecetaDatabase(clinica);
    }

    @Test
    void guardaDatosDePacienteMedicoAlergiasYReceta() throws Exception {
        PacienteForm form = new PacienteForm();
        form.setNombre("Paciente de prueba");
        form.setTelefono("6621234567");
        long paciente = clinica.crearPaciente(form);

        long id = recetas.registrar(paciente, 1, "Dra. Prueba", "12345", "Medicina general", "EST-1",
                LocalDate.now(), LocalDate.of(1990, 1, 2), "F", true, "Polen", "Indicaciones de prueba", "doctora");

        var receta = recetas.buscar(id).orElseThrow();
        assertEquals("Paciente de prueba", receta.pacienteNombre());
        assertEquals("Dra. Prueba", receta.medicoNombre());
        assertEquals("Polen", receta.alergias());
        assertEquals("Indicaciones de prueba", receta.indicaciones());
        assertTrue(receta.alergia());
    }
}
