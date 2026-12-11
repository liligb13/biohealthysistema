package biohealthy.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import biohealthy.models.Dinero;
import biohealthy.models.Servicio;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CobrosTest {
    static final Servicio MENOR = new Servicio(2, "Ozono menor", 100000, "PORCENTAJE", 4000, true);
    static final Servicio MAYOR = new Servicio(4, "Ozono mayor", 220000, "FIJA", 60000, true);
    static final Servicio CONSULTA = new Servicio(5, "Consulta", 100000, "NINGUNA", 0, true);

    @Test
    void comisionesDeLosReportes() {
        assertEquals(40000, MENOR.comision(100000), "ozono menor: 60/40 = $400");
        assertEquals(60000, MAYOR.comision(220000), "ozono mayor: $600 fijos");
        assertEquals(0, CONSULTA.comision(100000));
        assertEquals(0, MENOR.comision(0), "cortesía de porcentaje no paga");
    }

    @Test
    void dineroSeEscribeYSeLee() {
        assertEquals(120050, Dinero.parse("$1,200.50"));
        assertEquals("$2,200.00", Dinero.texto(220000));
        assertThrows(IllegalArgumentException.class, () -> Dinero.parse("abc"));
        assertThrows(IllegalArgumentException.class, () -> Dinero.parse("-5"));
    }

    @Test
    void pagoEfectivoTarjetaYCombinado() {
        var items = List.of(new Cobros.Item(MENOR, false), new Cobros.Item(CONSULTA, false));
        assertEquals(200000, Cobros.calcular(items, "EFECTIVO", 0).efectivo());
        assertEquals(200000, Cobros.calcular(items, "TARJETA", 0).tarjeta());
        var mixto = Cobros.calcular(items, "COMBINADO", 120000);
        assertEquals(80000, mixto.tarjeta());
        assertEquals(40000, mixto.comision());
        assertThrows(IllegalArgumentException.class, () -> Cobros.calcular(items, "COMBINADO", 200000));
        assertThrows(IllegalArgumentException.class, () -> Cobros.calcular(items, "", 0));
        assertThrows(IllegalArgumentException.class, () -> Cobros.calcular(List.of(), "EFECTIVO", 0));
    }

    @Test
    void cortesiaCobraCeroPeroElMedicoGanaElFijo() {
        var c = Cobros.calcular(List.of(new Cobros.Item(MAYOR, true)), "", 0);
        assertEquals(0, c.total());
        assertEquals(60000, c.comision());
    }

    @TempDir
    Path carpeta;

    @Test
    void corteDelDiaSumaEfectivoYTarjetaYNoCobraDosVecesLaMismaCita() throws Exception {
        var clinica = new ClinicaDatabase(carpeta.resolve("c.db"));
        var caja = new CajaDatabase(clinica);
        var f = new biohealthy.models.PacienteForm();
        f.setNombre("Ana Ruiz");
        f.setTelefono("6621234567");
        long paciente = clinica.crearPaciente(f);
        long cita = clinica.crearCita(paciente, 1, 2, LocalDate.now().atTime(10, 0), "");
        var items = List.of(new Cobros.Item(MENOR, false));
        long id = caja.registrar(cita, paciente, 1, LocalDateTime.now(), items, Cobros.calcular(items, "COMBINADO", 30000), "caja");
        assertTrue(id > 0);
        assertEquals(-1, caja.registrar(cita, paciente, 1, LocalDateTime.now(), items, Cobros.calcular(items, "EFECTIVO", 0), "caja"));
        var itemsMayor = List.of(new Cobros.Item(MAYOR, false));
        caja.registrar(0, paciente, 2, LocalDateTime.now(), itemsMayor, Cobros.calcular(itemsMayor, "TARJETA", 0), "caja");
        var corte = Corte.de(caja.cobrosEntre(LocalDate.now(), LocalDate.now().plusDays(1), 0));
        assertEquals(2, corte.cobros());
        assertEquals(320000, corte.total());
        assertEquals(30000, corte.efectivo());
        assertEquals(290000, corte.tarjeta());
        assertEquals(100000, corte.comisiones());
        assertEquals(220000, corte.clinica());
        assertEquals(0, corte.cobrosEfectivo());
        assertEquals(1, corte.cobrosTarjeta());
        assertEquals(1, corte.cobrosCombinados());
        assertEquals(0, corte.efectivoSimple());
        assertEquals(220000, corte.tarjetaSimple());
        assertEquals(30000, corte.efectivoCombinado());
        assertEquals(70000, corte.tarjetaCombinada());
        assertTrue(caja.citasCobradas().contains(cita));
    }
}
