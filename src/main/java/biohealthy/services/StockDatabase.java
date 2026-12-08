package biohealthy.services;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

public class StockDatabase {
    public record Articulo(long id, String nombre, long existencia) {
    }

    public record Movimiento(long id, LocalDateTime fechaHora, String articulo, String tipo, long cantidad,
            long variacion, long existencia, String referencia, String usuario) {
    }

    private final String jdbcUrl;

    public StockDatabase(ClinicaDatabase base) throws SQLException {
        jdbcUrl = "jdbc:sqlite:" + base.archivo();
        try (Connection c = connect(); Statement s = c.createStatement()) {
            s.execute("CREATE TABLE IF NOT EXISTS stock_items ("
                    + "id INTEGER PRIMARY KEY AUTOINCREMENT,"
                    + "nombre TEXT NOT NULL COLLATE NOCASE UNIQUE,"
                    + "existencia INTEGER NOT NULL DEFAULT 0 CHECK(existencia >= 0))");
            s.execute("CREATE TABLE IF NOT EXISTS stock_movimientos ("
                    + "id INTEGER PRIMARY KEY AUTOINCREMENT,"
                    + "articulo_id INTEGER NOT NULL REFERENCES stock_items(id),"
                    + "fecha_hora TEXT NOT NULL,"
                    + "tipo TEXT NOT NULL CHECK(tipo IN ('ENTRADA','SALIDA','AJUSTE')),"
                    + "cantidad INTEGER NOT NULL CHECK(cantidad >= 0),"
                    + "variacion INTEGER NOT NULL,"
                    + "existencia INTEGER NOT NULL CHECK(existencia >= 0),"
                    + "referencia TEXT NOT NULL DEFAULT '',"
                    + "usuario TEXT NOT NULL)");
            s.execute("CREATE INDEX IF NOT EXISTS ix_stock_movimientos_fecha ON stock_movimientos(fecha_hora)");
        }
    }

    private Connection connect() throws SQLException {
        Connection c = DriverManager.getConnection(jdbcUrl);
        try (Statement s = c.createStatement()) {
            s.execute("PRAGMA foreign_keys = ON");
            s.execute("PRAGMA busy_timeout = 5000");
        }
        return c;
    }

    public void registrar(String nombre, String tipo, long cantidad, String referencia, String usuario,
            LocalDateTime cuando) throws SQLException {
        String articulo = nombre == null ? "" : nombre.trim();
        String motivo = referencia == null ? "" : referencia.trim();
        if (articulo.length() < 2 || articulo.length() > 120) {
            throw new IllegalArgumentException("El nombre del artículo debe tener entre 2 y 120 caracteres.");
        }
        if (!List.of("ENTRADA", "SALIDA", "AJUSTE").contains(tipo)) {
            throw new IllegalArgumentException("El tipo de movimiento no es válido.");
        }
        if (cantidad < 0 || cantidad > 1_000_000_000L || (cantidad == 0 && !"AJUSTE".equals(tipo))) {
            throw new IllegalArgumentException("La cantidad debe ser mayor que cero; un ajuste puede dejar el stock en cero.");
        }
        if (motivo.length() > 240) {
            throw new IllegalArgumentException("La referencia no puede exceder 240 caracteres.");
        }

        try (Connection c = connect()) {
            c.setAutoCommit(false);
            try {
                long id = buscarId(c, articulo);
                long existenciaActual = 0;
                if (id == 0) {
                    if ("SALIDA".equals(tipo)) {
                        throw new IllegalArgumentException("No se puede registrar una salida de un artículo nuevo.");
                    }
                    try (PreparedStatement insert = c.prepareStatement(
                            "INSERT INTO stock_items(nombre,existencia) VALUES(?,0)",
                            Statement.RETURN_GENERATED_KEYS)) {
                        insert.setString(1, articulo);
                        insert.executeUpdate();
                        try (ResultSet keys = insert.getGeneratedKeys()) {
                            if (!keys.next()) {
                                throw new SQLException("No se pudo crear el artículo de inventario.");
                            }
                            id = keys.getLong(1);
                        }
                    }
                } else {
                    existenciaActual = existencia(c, id);
                }

                long variacion = switch (tipo) {
                    case "ENTRADA" -> cantidad;
                    case "SALIDA" -> -cantidad;
                    case "AJUSTE" -> cantidad - existenciaActual;
                    default -> throw new IllegalArgumentException("El tipo de movimiento no es válido.");
                };
                long existenciaNueva = existenciaActual + variacion;
                if (existenciaNueva < 0) {
                    throw new IllegalArgumentException("La salida excede las existencias actuales (" + existenciaActual + ").");
                }
                try (PreparedStatement update = c.prepareStatement(
                        "UPDATE stock_items SET existencia=? WHERE id=?")) {
                    update.setLong(1, existenciaNueva);
                    update.setLong(2, id);
                    update.executeUpdate();
                }
                try (PreparedStatement insert = c.prepareStatement(
                        "INSERT INTO stock_movimientos(articulo_id,fecha_hora,tipo,cantidad,variacion,existencia,"
                                + "referencia,usuario) VALUES(?,?,?,?,?,?,?,?)")) {
                    insert.setLong(1, id);
                    insert.setString(2, cuando.withNano(0).toString());
                    insert.setString(3, tipo);
                    insert.setLong(4, cantidad);
                    insert.setLong(5, variacion);
                    insert.setLong(6, existenciaNueva);
                    insert.setString(7, motivo);
                    insert.setString(8, usuario);
                    insert.executeUpdate();
                }
                c.commit();
            } catch (SQLException | RuntimeException e) {
                c.rollback();
                throw e;
            }
        }
    }

    public List<Articulo> articulos() throws SQLException {
        List<Articulo> items = new ArrayList<>();
        try (Connection c = connect(); Statement s = c.createStatement();
                ResultSet r = s.executeQuery("SELECT id,nombre,existencia FROM stock_items ORDER BY nombre COLLATE NOCASE")) {
            while (r.next()) {
                items.add(new Articulo(r.getLong("id"), r.getString("nombre"), r.getLong("existencia")));
            }
        }
        return items;
    }

    public List<Movimiento> movimientos(LocalDate desde, LocalDate hasta) throws SQLException {
        String sql = "SELECT m.id,m.fecha_hora,i.nombre,m.tipo,m.cantidad,m.variacion,m.existencia,m.referencia,m.usuario "
                + "FROM stock_movimientos m JOIN stock_items i ON i.id=m.articulo_id "
                + "WHERE m.fecha_hora>=? AND m.fecha_hora<? ORDER BY m.fecha_hora DESC,m.id DESC";
        try (Connection c = connect(); PreparedStatement p = c.prepareStatement(sql)) {
            p.setString(1, desde.atStartOfDay().toString());
            p.setString(2, hasta.atStartOfDay().toString());
            List<Movimiento> items = new ArrayList<>();
            try (ResultSet r = p.executeQuery()) {
                while (r.next()) {
                    items.add(new Movimiento(r.getLong("id"), LocalDateTime.parse(r.getString("fecha_hora")),
                            r.getString("nombre"), r.getString("tipo"), r.getLong("cantidad"),
                            r.getLong("variacion"), r.getLong("existencia"), r.getString("referencia"),
                            r.getString("usuario")));
                }
            }
            return items;
        }
    }

    private static long buscarId(Connection c, String nombre) throws SQLException {
        try (PreparedStatement p = c.prepareStatement(
                "SELECT id FROM stock_items WHERE nombre=? COLLATE NOCASE")) {
            p.setString(1, nombre);
            try (ResultSet r = p.executeQuery()) {
                return r.next() ? r.getLong(1) : 0;
            }
        }
    }

    private static long existencia(Connection c, long id) throws SQLException {
        try (PreparedStatement p = c.prepareStatement("SELECT existencia FROM stock_items WHERE id=?")) {
            p.setLong(1, id);
            try (ResultSet r = p.executeQuery()) {
                if (!r.next()) {
                    throw new SQLException("El artículo de inventario ya no existe.");
                }
                return r.getLong(1);
            }
        }
    }
}
