package biohealthy.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import biohealthy.models.Cita;
import biohealthy.models.PacienteForm;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ClinicaDatabaseTest {
    @TempDir
    Path carpeta;
    ClinicaDatabase db;

    @BeforeEach
    void preparar() throws Exception {
        db = new ClinicaDatabase(carpeta.resolve("prueba.db"));
    }

    private static PacienteForm form(String nombre, String tel) {
        PacienteForm f = new PacienteForm();
        f.setNombre(nombre);
        f.setTelefono(tel);
        return f;
    }

    @Test
    void siembraMedicosYServicios() throws Exception {
        assertEquals(2, db.medicosActivos().size());
        assertEquals(6, db.serviciosActivos().size());
        assertEquals("$500.00", servicio("Vacuna").precio());
        assertEquals("$1,000.00", servicio("Ozono menor").precio());
        assertEquals("$1,500.00", servicio("Ozono mayor (directo)").precio());
        assertEquals("$2,200.00", servicio("Ozono mayor").precio());
        assertEquals("$1,000.00", servicio("Consulta").precio());
        assertEquals("$500.00", servicio("Consulta pediátrica").precio());
        assertEquals(biohealthy.models.Servicio.OZONO_MENOR, servicio("Ozono menor").formatoEnfermeria());
        assertEquals(biohealthy.models.Servicio.OZONO_MAYOR, servicio("Ozono mayor").formatoEnfermeria());
        assertEquals(biohealthy.models.Servicio.HOJA_ENFERMERIA, servicio("Consulta").formatoEnfermeria());
    }

    private biohealthy.models.Servicio servicio(String nombre) throws Exception {
        return db.serviciosActivos().stream()
                .filter(servicio -> servicio.nombre().equals(nombre))
                .findFirst()
                .orElseThrow();
    }

    @Test
    void pacienteTieneExpedienteYSeBuscaPorNombreTelefonoYNumero() throws Exception {
        long id = db.crearPaciente(form("María López", "6621234567"));
        var paciente = db.buscarPaciente(id).orElseThrow();
        assertEquals("%05d".formatted(id), paciente.expediente());
        assertEquals(1, db.listarPacientes("López", 10).size());
        assertEquals(1, db.listarPacientes("662123", 10).size());
        assertEquals(1, db.listarPacientes(paciente.expediente(), 10).size());
        assertTrue(db.listarPacientes("100%", 10).isEmpty(), "el % no debe actuar como comodín");
    }

    @Test
    void validaElFormulario() {
        assertFalse(form("", "123").errores().isEmpty());
        assertTrue(form("Juan Pérez", "662 123 4567").errores().isEmpty());
        PacienteForm malCorreo = form("Juan Pérez", "6621234567");
        malCorreo.setCorreo("noesuncorreo");
        assertEquals(1, malCorreo.errores().size());
    }

    @Test
    void ningunMedicoTieneDosCitasALaMismaHoraPeroCanceladaLiberaElHorario() throws Exception {
        long paciente = db.crearPaciente(form("Ana Ruiz", "6621234567"));
        LocalDateTime hora = LocalDate.now().plusDays(2).atTime(10, 0);
        long primera = db.crearCita(paciente, 1, 1, hora, "");
        assertTrue(primera > 0);
        assertEquals(-1, db.crearCita(paciente, 1, 2, hora, ""));
        assertTrue(db.crearCita(paciente, 2, 2, hora, "") > 0, "otro médico sí puede a esa hora");
        db.cancelarCita(primera);
        assertTrue(db.crearCita(paciente, 1, 2, hora, "") > 0);
    }

    @Test
    void confirmaYListaPorDia() throws Exception {
        long paciente = db.crearPaciente(form("Ana Ruiz", "6621234567"));
        LocalDate dia = LocalDate.now().plusDays(1);
        long id = db.crearCita(paciente, 2, 3, dia.atTime(9, 30), "ayunas");
        db.confirmarCita(id);
        Cita cita = db.citasDelDia(dia).get(0);
        assertTrue(cita.confirmada());
        assertEquals("#E67E22", cita.medicoColor());
        assertEquals(0, db.citasDelDia(dia.plusDays(1)).size());
        assertEquals(0, db.canceladasEntre(dia, dia.plusDays(1)));
    }

    @Test
    void citaConservaTodosLosServiciosSeleccionados() throws Exception {
        long paciente = db.crearPaciente(form("Ana Ruiz", "6621234567"));
        LocalDate dia = LocalDate.now().plusDays(1);
        long id = db.crearCita(paciente, 1, List.of(1L, 3L, 5L),
                dia.atTime(10, 0), "varios tratamientos");

        Cita cita = db.buscarCita(id).orElseThrow();
        assertEquals(List.of(1L, 3L, 5L), cita.servicioIds());
        assertEquals("Vacuna, Ozono mayor, Consulta", cita.servicioNombre());

        ClinicaDatabase reabierta = new ClinicaDatabase(carpeta.resolve("prueba.db"));
        Cita persistida = reabierta.buscarCita(id).orElseThrow();
        assertEquals(List.of(1L, 3L, 5L), persistida.servicioIds());
    }

    @Test
    void conservaFormatoEnfermeriaConfiguradoAlReabrirLaBase() throws Exception {
        biohealthy.models.Servicio menor = servicio("Ozono menor");
        assertTrue(db.guardarServicio(menor.id(), menor.nombre(), menor.precioCentavos(),
                menor.comisionTipo(), menor.comisionValor(), biohealthy.models.Servicio.SIGNOS_VITALES, true));

        ClinicaDatabase reabierta = new ClinicaDatabase(carpeta.resolve("prueba.db"));

        assertEquals(biohealthy.models.Servicio.SIGNOS_VITALES,
                reabierta.buscarServicio(menor.id()).orElseThrow().formatoEnfermeria());
    }
}
