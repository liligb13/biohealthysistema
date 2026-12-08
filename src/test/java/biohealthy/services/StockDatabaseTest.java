package biohealthy.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.file.Path;
import java.time.LocalDateTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class StockDatabaseTest {
    @TempDir
    Path carpeta;
    StockDatabase stock;

    @BeforeEach
    void preparar() throws Exception {
        stock = new StockDatabase(new ClinicaDatabase(carpeta.resolve("stock.db")));
    }

    @Test
    void registraEntradasSalidasYAjustesSinPermitirExistenciasNegativas() throws Exception {
        LocalDateTime ahora = LocalDateTime.now();
        stock.registrar("Guantes", "ENTRADA", 12, "Compra", "usuario", ahora);
        stock.registrar("Guantes", "SALIDA", 3, "Uso", "usuario", ahora.plusMinutes(1));
        stock.registrar("Guantes", "AJUSTE", 6, "Conteo físico", "usuario", ahora.plusMinutes(2));

        assertEquals(6, stock.articulos().get(0).existencia());
        assertThrows(IllegalArgumentException.class,
                () -> stock.registrar("Guantes", "SALIDA", 7, "", "usuario", ahora.plusMinutes(3)));
        assertEquals(3, stock.movimientos(ahora.toLocalDate(), ahora.toLocalDate().plusDays(1)).size());
        assertEquals(-3, stock.movimientos(ahora.toLocalDate(), ahora.toLocalDate().plusDays(1))
                .get(0).variacion());
    }
}
