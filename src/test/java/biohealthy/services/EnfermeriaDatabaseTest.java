package biohealthy.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import biohealthy.models.PacienteForm;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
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
        assertEquals("HOJA_ENFERMERIA", registro.tipo());
        assertEquals("68.5", registro.dato("peso"));
    }

    @Test
    void savesSpecificNursingFormatDetails() throws Exception {
        ClinicaDatabase clinica = new ClinicaDatabase(tempDirectory.resolve("biohealthy.db"));
        PacienteForm paciente = new PacienteForm();
        paciente.setNombre("Paciente Formatos");
        paciente.setTelefono("5551234567");
        long pacienteId = clinica.crearPaciente(paciente);
        EnfermeriaDatabase enfermeria = new EnfermeriaDatabase(clinica);
        Map<String, String> datos = new LinkedHashMap<>();
        datos.put("solucionHartmann", "1");
        datos.put("mlMVI", "12.5");
        datos.put("horaAplicacion", "09:30");
        datos.put("aplica", "Enfermera prueba");

        enfermeria.registrar(pacienteId, LocalDateTime.of(2026, 12, 11, 9, 30),
                "OZONO_MENOR", datos, "enfermera");

        EnfermeriaDatabase.Registro registro = enfermeria.recientes(pacienteId, 10).get(0);
        assertEquals("OZONO_MENOR", registro.tipo());
        assertEquals("1", registro.dato("solucionHartmann"));
        assertEquals("12.5", registro.dato("mlMVI"));
        assertEquals("09:30", registro.dato("horaAplicacion"));
        assertEquals("Enfermera prueba", registro.dato("aplica"));
    }

    @Test
    void migratesExistingRecordsWithoutLosingData() throws Exception {
        Path archivo = tempDirectory.resolve("biohealthy.db");
        ClinicaDatabase clinica = new ClinicaDatabase(archivo);
        PacienteForm paciente = new PacienteForm();
        paciente.setNombre("Paciente Anterior");
        paciente.setTelefono("5551234567");
        long pacienteId = clinica.crearPaciente(paciente);
        try (var connection = DriverManager.getConnection("jdbc:sqlite:" + archivo);
                Statement statement = connection.createStatement()) {
            statement.execute("CREATE TABLE hojas_enfermeria ("
                    + "id INTEGER PRIMARY KEY AUTOINCREMENT,"
                    + "paciente_id INTEGER NOT NULL REFERENCES pacientes(id),"
                    + "fecha_hora TEXT NOT NULL,"
                    + "peso REAL,"
                    + "temperatura REAL,"
                    + "frecuencia_cardiaca INTEGER,"
                    + "saturacion_oxigeno INTEGER,"
                    + "glucosa REAL,"
                    + "presion_arterial TEXT NOT NULL DEFAULT '',"
                    + "tratamiento TEXT NOT NULL DEFAULT '',"
                    + "observaciones TEXT NOT NULL DEFAULT '',"
                    + "usuario TEXT NOT NULL,"
                    + "creado TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP)");
            statement.execute("INSERT INTO hojas_enfermeria(paciente_id,fecha_hora,peso,temperatura,"
                    + "frecuencia_cardiaca,saturacion_oxigeno,glucosa,presion_arterial,"
                    + "tratamiento,observaciones,usuario) VALUES("
                    + pacienteId + ", '2026-12-11T09:30', 70, 36.5, 75, 98, 92, '120/80',"
                    + "'Ozono menor', 'Registro previo', 'enfermera')");
        }

        EnfermeriaDatabase enfermeria = new EnfermeriaDatabase(clinica);
        EnfermeriaDatabase.Registro registro = enfermeria.recientes(pacienteId, 10).get(0);

        assertEquals("HOJA_ENFERMERIA", registro.tipo());
        assertEquals("70.0", registro.dato("peso"));
        assertEquals("120/80", registro.dato("presionArterial"));
        assertEquals("Registro previo", registro.dato("observaciones"));
    }
}
