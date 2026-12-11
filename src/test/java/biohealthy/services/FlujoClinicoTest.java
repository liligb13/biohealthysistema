package biohealthy.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import biohealthy.models.PacienteForm;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class FlujoClinicoTest {
    @TempDir
    Path carpeta;
    ClinicaDatabase clinica;
    StockDatabase stock;
    HistoriaClinicaDatabase historia;
    long pacienteId;
    long citaId;

    @BeforeEach
    void preparar() throws Exception {
        clinica = new ClinicaDatabase(carpeta.resolve("flujo.db"));
        stock = new StockDatabase(clinica);
        historia = new HistoriaClinicaDatabase(clinica);
        PacienteForm paciente = new PacienteForm();
        paciente.setNombre("Paciente Flujo");
        paciente.setTelefono("6621234567");
        pacienteId = clinica.crearPaciente(paciente);
        citaId = clinica.crearCita(pacienteId, 1, 2, LocalDate.now().atTime(10, 0), "");
    }

    @Test
    void avanzaDeNotaAPreparacionYCobro() throws Exception {
        assertEquals(1, clinica.confirmarCita(citaId));
        assertEquals(1, clinica.avanzarDespuesDeNota(citaId, true));
        assertTrue(clinica.buscarCita(citaId).orElseThrow().porPreparar());

        assertEquals(1, clinica.iniciarTratamiento(citaId));
        assertTrue(clinica.buscarCita(citaId).orElseThrow().preparado());

        assertEquals(1, clinica.marcarPorCobrar(citaId));
        assertTrue(clinica.buscarCita(citaId).orElseThrow().porCobrar());
        assertEquals(1, clinica.marcarCobrada(citaId));
        assertTrue(clinica.buscarCita(citaId).orElseThrow().cobrada());
    }

    @Test
    void servicioSinInsumosAvanzaDirectamenteAPorCobrar() throws Exception {
        clinica.confirmarCita(citaId);

        assertEquals(1, clinica.avanzarDespuesDeNota(citaId, false));

        assertTrue(clinica.buscarCita(citaId).orElseThrow().porCobrar());
    }

    @Test
    void preparaConInsumosConfiguradosYDescuentaInventario() throws Exception {
        LocalDateTime ahora = LocalDateTime.now();
        stock.registrar("Jeringa 20 ml", "ENTRADA", 10, "Compra", "almacen", ahora);
        long articuloId = stock.articulos().get(0).id();
        stock.guardarInsumosServicio(2, List.of(
                new StockDatabase.InsumoServicio(articuloId, "Jeringa 20 ml", 2, 10)));
        clinica.confirmarCita(citaId);
        clinica.marcarPorPreparar(citaId);

        assertTrue(stock.prepararCita(citaId,
                List.of(new StockDatabase.InsumoServicio(articuloId, "Jeringa 20 ml", 2, 10)),
                "enfermera", ahora.plusMinutes(5)));

        assertEquals(8, stock.articulos().get(0).existencia());
        assertTrue(clinica.buscarCita(citaId).orElseThrow().porCobrar());
    }

    @Test
    void noDescuentaCuandoNoHayExistenciasSuficientes() throws Exception {
        LocalDateTime ahora = LocalDateTime.now();
        stock.registrar("Guantes", "ENTRADA", 1, "Compra", "almacen", ahora);
        long articuloId = stock.articulos().get(0).id();
        stock.guardarInsumosServicio(2, List.of(
                new StockDatabase.InsumoServicio(articuloId, "Guantes", 2, 1)));
        clinica.confirmarCita(citaId);
        clinica.marcarPorPreparar(citaId);

        assertThrows(IllegalArgumentException.class, () -> stock.prepararCita(citaId,
                List.of(new StockDatabase.InsumoServicio(articuloId, "Guantes", 2, 1)),
                "enfermera", ahora.plusMinutes(5)));

        assertEquals(1, stock.articulos().get(0).existencia());
        assertTrue(clinica.buscarCita(citaId).orElseThrow().porPreparar());
    }

    @Test
    void guardaHistoriaClinicaYNotaDeEvolucionPorPaciente() throws Exception {
        historia.registrar(pacienteId, "HISTORIA_CLINICA", LocalDateTime.now(),
                Map.of("motivoConsulta", "Dolor", "diagnostico", "Control"), "medico");
        historia.registrar(pacienteId, "NOTA_EVOLUCION", LocalDateTime.now().plusMinutes(1),
                Map.of("evolucion", "Mejoría"), "medico");

        List<HistoriaClinicaDatabase.Nota> notas = historia.recientes(pacienteId, 10);
        assertEquals(2, notas.size());
        assertEquals("NOTA_EVOLUCION", notas.get(0).tipo());
        assertEquals("Mejoría", notas.get(0).dato("evolucion"));
    }
}
