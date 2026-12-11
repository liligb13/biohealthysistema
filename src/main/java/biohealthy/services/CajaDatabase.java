package biohealthy.services;
import biohealthy.models.Cobro;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class CajaDatabase {
    public record ItemCobro(long cobroId, String nombre, long precioCentavos, long precioRegularCentavos,
            boolean cortesia, long comisionCentavos) {
    }

    private final String jdbcUrl;

    public CajaDatabase(ClinicaDatabase base) throws SQLException {
        jdbcUrl = "jdbc:sqlite:" + base.archivo();
        try (Connection c = connect(); Statement s = c.createStatement()) {
            s.execute("CREATE TABLE IF NOT EXISTS cobros ("
                    + "id INTEGER PRIMARY KEY AUTOINCREMENT,"
                    + "cita_id INTEGER UNIQUE REFERENCES citas(id),"
                    + "paciente_id INTEGER NOT NULL REFERENCES pacientes(id),"
                    + "medico_id INTEGER NOT NULL REFERENCES medicos(id),"
                    + "fecha_hora TEXT NOT NULL,"
                    + "total_centavos INTEGER NOT NULL CHECK(total_centavos >= 0),"
                    + "efectivo_centavos INTEGER NOT NULL CHECK(efectivo_centavos >= 0),"
                    + "tarjeta_centavos INTEGER NOT NULL CHECK(tarjeta_centavos >= 0),"
                    + "cobrado_por TEXT NOT NULL,"
                    + "CHECK(efectivo_centavos + tarjeta_centavos = total_centavos))");
            s.execute("CREATE TABLE IF NOT EXISTS cobro_items ("
                    + "id INTEGER PRIMARY KEY AUTOINCREMENT,"
                    + "cobro_id INTEGER NOT NULL REFERENCES cobros(id),"
                    + "servicio_id INTEGER NOT NULL REFERENCES servicios(id),"
                    + "nombre TEXT NOT NULL,"
                    + "precio_centavos INTEGER NOT NULL CHECK(precio_centavos >= 0),"
                    + "precio_regular_centavos INTEGER NOT NULL DEFAULT 0 CHECK(precio_regular_centavos >= 0),"
                    + "cortesia INTEGER NOT NULL DEFAULT 0 CHECK(cortesia IN (0,1)),"
                    + "comision_centavos INTEGER NOT NULL CHECK(comision_centavos >= 0))");
            agregarPrecioRegularCobroItem(s);
            s.execute("CREATE INDEX IF NOT EXISTS ix_cobros_fecha ON cobros(fecha_hora)");
            s.execute("CREATE TABLE IF NOT EXISTS cierres_caja ("
                    + "dia TEXT PRIMARY KEY,"
                    + "cerrado_en TEXT NOT NULL,"
                    + "cerrado_por TEXT NOT NULL)");
        }
    }

    private static void agregarPrecioRegularCobroItem(Statement statement) throws SQLException {
        boolean existe = false;
        try (ResultSet columns = statement.getConnection().getMetaData()
                .getColumns(null, null, "cobro_items", null)) {
            while (columns.next()) {
                existe |= "precio_regular_centavos".equalsIgnoreCase(columns.getString("COLUMN_NAME"));
            }
        }
        if (!existe) {
            statement.execute("ALTER TABLE cobro_items ADD COLUMN precio_regular_centavos INTEGER "
                    + "NOT NULL DEFAULT 0 CHECK(precio_regular_centavos >= 0)");
            statement.execute("UPDATE cobro_items SET precio_regular_centavos="
                    + "(SELECT precio_centavos FROM servicios WHERE servicios.id=cobro_items.servicio_id)");
        }
    }

    private Connection connect() throws SQLException {
        Connection connection = DriverManager.getConnection(jdbcUrl);
        try (Statement statement = connection.createStatement()) {
            statement.execute("PRAGMA foreign_keys = ON");
            statement.execute("PRAGMA busy_timeout = 5000");
        }
        return connection;
    }

    public long registrar(long citaId, long pacienteId, long medicoId, LocalDateTime cuando,
            List<Cobros.Item> items, Cobros.Calculo calculo, String usuario) throws SQLException {
        try (Connection c = connect()) {
            c.setAutoCommit(false);
            try {
                if (estaCerrado(c, cuando.toLocalDate())) {
                    c.rollback();
                    return -2;
                }
                long id;
                try (PreparedStatement p = c.prepareStatement(
                        "INSERT INTO cobros(cita_id,paciente_id,medico_id,fecha_hora,total_centavos,efectivo_centavos,"
                                + "tarjeta_centavos,cobrado_por) VALUES (?,?,?,?,?,?,?,?)",
                        Statement.RETURN_GENERATED_KEYS)) {
                    if (citaId > 0) {
                        p.setLong(1, citaId);
                    } else {
                        p.setNull(1, java.sql.Types.INTEGER);
                    }
                    p.setLong(2, pacienteId);
                    p.setLong(3, medicoId);
                    p.setString(4, cuando.withNano(0).toString());
                    p.setLong(5, calculo.total());
                    p.setLong(6, calculo.efectivo());
                    p.setLong(7, calculo.tarjeta());
                    p.setString(8, usuario);
                    p.executeUpdate();
                    try (ResultSet keys = p.getGeneratedKeys()) {
                        keys.next();
                        id = keys.getLong(1);
                    }
                }
                try (PreparedStatement p = c.prepareStatement(
                        "INSERT INTO cobro_items(cobro_id,servicio_id,nombre,precio_centavos,"
                                + "precio_regular_centavos,cortesia,comision_centavos) VALUES (?,?,?,?,?,?,?)")) {
                    for (Cobros.Item item : items) {
                        p.setLong(1, id);
                        p.setLong(2, item.servicio().id());
                        p.setString(3, item.servicio().nombre());
                        p.setLong(4, item.cobrado());
                        p.setLong(5, item.servicio().precioCentavos());
                        p.setInt(6, item.cortesia() ? 1 : 0);
                        p.setLong(7, item.comision());
                        p.executeUpdate();
                    }
                }
                c.commit();
                return id;
            } catch (SQLException e) {
                c.rollback();
                if (e.getMessage() != null && e.getMessage().contains("UNIQUE")) {
                    return -1;
                }
                throw e;
            }
        }
    }

    private static final String SELECT = "SELECT c.id, c.fecha_hora, c.paciente_id, p.nombre AS pnombre, c.medico_id, "
            + "m.nombre AS mnombre, m.color AS mcolor, c.total_centavos, c.efectivo_centavos, c.tarjeta_centavos, "
            + "COALESCE((SELECT SUM(comision_centavos) FROM cobro_items i WHERE i.cobro_id=c.id),0) AS comision, "
            + "COALESCE((SELECT SUM(cortesia) FROM cobro_items i WHERE i.cobro_id=c.id),0) AS cortesias, "
            + "COALESCE((SELECT group_concat(CASE WHEN cortesia=1 THEN nombre || ' (cortesía)' ELSE nombre END, ', ') "
            + "FROM cobro_items i WHERE i.cobro_id=c.id),'') AS servicios, c.cobrado_por "
            + "FROM cobros c JOIN pacientes p ON p.id=c.paciente_id JOIN medicos m ON m.id=c.medico_id ";

    public List<Cobro> cobrosEntre(LocalDate desde, LocalDate hasta, long medicoId) throws SQLException {
        String sql = SELECT + "WHERE c.fecha_hora >= ? AND c.fecha_hora < ? "
                + (medicoId > 0 ? "AND c.medico_id = ? " : "") + "ORDER BY c.fecha_hora, c.id";
        try (Connection c = connect(); PreparedStatement p = c.prepareStatement(sql)) {
            p.setString(1, desde.atStartOfDay().toString());
            p.setString(2, hasta.atStartOfDay().toString());
            if (medicoId > 0) {
                p.setLong(3, medicoId);
            }
            List<Cobro> lista = new ArrayList<>();
            try (ResultSet r = p.executeQuery()) {
                while (r.next()) {
                    lista.add(new Cobro(r.getLong("id"), LocalDateTime.parse(r.getString("fecha_hora")),
                            r.getLong("paciente_id"), r.getString("pnombre"), r.getLong("medico_id"),
                            r.getString("mnombre"), r.getString("mcolor"), r.getLong("total_centavos"),
                            r.getLong("efectivo_centavos"), r.getLong("tarjeta_centavos"), r.getLong("comision"),
                            r.getInt("cortesias"), r.getString("servicios"), r.getString("cobrado_por")));
                }
            }

            return lista;
        }
    }

    public List<ItemCobro> itemsEntre(LocalDate desde, LocalDate hasta) throws SQLException {
        List<ItemCobro> items = new ArrayList<>();
        try (Connection connection = connect(); PreparedStatement query = connection.prepareStatement(
                "SELECT i.cobro_id,i.nombre,i.precio_centavos,i.precio_regular_centavos AS precio_regular,"
                        + "i.cortesia,i.comision_centavos FROM cobro_items i "
                        + "JOIN cobros c ON c.id=i.cobro_id "
                        + "WHERE c.fecha_hora>=? AND c.fecha_hora<? ORDER BY c.fecha_hora,i.id")) {
            query.setString(1, desde.atStartOfDay().toString());
            query.setString(2, hasta.atStartOfDay().toString());
            try (ResultSet rows = query.executeQuery()) {
                while (rows.next()) {
                    items.add(new ItemCobro(rows.getLong("cobro_id"), rows.getString("nombre"),
                            rows.getLong("precio_centavos"), rows.getLong("precio_regular"),
                            rows.getInt("cortesia") == 1, rows.getLong("comision_centavos")));
                }
            }
        }
        return items;
    }

    public Set<Long> citasCobradas() throws SQLException {
        Set<Long> ids = new HashSet<>();
        try (Connection c = connect(); Statement s = c.createStatement();
                ResultSet r = s.executeQuery("SELECT cita_id FROM cobros WHERE cita_id IS NOT NULL")) {
            while (r.next()) {
                ids.add(r.getLong(1));
            }
        }
        return ids;
    }

    public record Cierre(String dia, String fechaHora, String usuario) {
    }

    public boolean diaCerrado(LocalDate dia) throws SQLException {
        try (Connection c = connect(); PreparedStatement p = c.prepareStatement(
                "SELECT 1 FROM cierres_caja WHERE dia=?")) {
            p.setString(1, dia.toString());
            try (ResultSet r = p.executeQuery()) {
                return r.next();
            }
        }
    }

    public Cierre cierre(LocalDate dia) throws SQLException {
        try (Connection c = connect(); PreparedStatement p = c.prepareStatement(
                "SELECT dia,cerrado_en,cerrado_por FROM cierres_caja WHERE dia=?")) {
            p.setString(1, dia.toString());
            try (ResultSet r = p.executeQuery()) {
                return r.next() ? new Cierre(r.getString("dia"), r.getString("cerrado_en"),
                        r.getString("cerrado_por")) : null;
            }
        }
    }

    public boolean cerrarDia(LocalDate dia, LocalDateTime cuando, String usuario) throws SQLException {
        try (Connection c = connect(); PreparedStatement p = c.prepareStatement(
                "INSERT OR IGNORE INTO cierres_caja(dia,cerrado_en,cerrado_por) VALUES(?,?,?)")) {
            p.setString(1, dia.toString());
            p.setString(2, cuando.withNano(0).toString());
            p.setString(3, usuario);
            return p.executeUpdate() == 1;
        }
    }

    public boolean desbloquearDia(LocalDate dia) throws SQLException {
        try (Connection connection = connect(); PreparedStatement statement = connection.prepareStatement(
                "DELETE FROM cierres_caja WHERE dia=?")) {
            statement.setString(1, dia.toString());
            return statement.executeUpdate() == 1;
        }
    }

    private static boolean estaCerrado(Connection connection, LocalDate dia) throws SQLException {
        try (PreparedStatement p = connection.prepareStatement("SELECT 1 FROM cierres_caja WHERE dia=?")) {
            p.setString(1, dia.toString());
            try (ResultSet r = p.executeQuery()) {
                return r.next();
            }
        }
    }
}
