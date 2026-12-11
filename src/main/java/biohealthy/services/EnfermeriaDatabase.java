package biohealthy.services;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

public class EnfermeriaDatabase {
    private final String jdbcUrl;

    public record Registro(long id, long pacienteId, String paciente, LocalDateTime fechaHora, Double peso,
            Double temperatura, Integer frecuenciaCardiaca, Integer saturacionOxigeno, Double glucosa,
            String presionArterial, String tratamiento, String observaciones, String usuario) {
    }

    public EnfermeriaDatabase(ClinicaDatabase clinicaDatabase) throws SQLException {
        jdbcUrl = "jdbc:sqlite:" + clinicaDatabase.archivo();
        initialize();
    }

    private Connection connect() throws SQLException {
        Connection connection = DriverManager.getConnection(jdbcUrl);
        try (Statement statement = connection.createStatement()) {
            statement.execute("PRAGMA foreign_keys = ON");
            statement.execute("PRAGMA busy_timeout = 5000");
        }
        return connection;
    }

    private void initialize() throws SQLException {
        try (Connection connection = connect(); Statement statement = connection.createStatement()) {
            statement.execute("CREATE TABLE IF NOT EXISTS hojas_enfermeria ("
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
            statement.execute("CREATE INDEX IF NOT EXISTS ix_hojas_enfermeria_paciente "
                    + "ON hojas_enfermeria(paciente_id, fecha_hora DESC)");
        }
    }

    public long registrar(long pacienteId, LocalDateTime fechaHora, Double peso, Double temperatura,
            Integer frecuenciaCardiaca, Integer saturacionOxigeno, Double glucosa, String presionArterial,
            String tratamiento, String observaciones, String usuario) throws SQLException {
        String sql = "INSERT INTO hojas_enfermeria(paciente_id,fecha_hora,peso,temperatura,"
                + "frecuencia_cardiaca,saturacion_oxigeno,glucosa,presion_arterial,"
                + "tratamiento,observaciones,usuario) VALUES(?,?,?,?,?,?,?,?,?,?,?)";
        try (Connection connection = connect();
                PreparedStatement insert = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            insert.setLong(1, pacienteId);
            insert.setString(2, fechaHora.toString());
            setNullable(insert, 3, peso);
            setNullable(insert, 4, temperatura);
            setNullable(insert, 5, frecuenciaCardiaca);
            setNullable(insert, 6, saturacionOxigeno);
            setNullable(insert, 7, glucosa);
            insert.setString(8, limitar(presionArterial, 20));
            insert.setString(9, limitar(tratamiento, 1000));
            insert.setString(10, limitar(observaciones, 2000));
            insert.setString(11, usuario);
            insert.executeUpdate();
            try (ResultSet keys = insert.getGeneratedKeys()) {
                keys.next();
                return keys.getLong(1);
            }
        }
    }

    public List<Registro> recientes(long pacienteId, int limite) throws SQLException {
        String sql = "SELECT h.*,p.nombre FROM hojas_enfermeria h "
                + "JOIN pacientes p ON p.id=h.paciente_id "
                + (pacienteId > 0 ? "WHERE h.paciente_id=? " : "")
                + "ORDER BY h.fecha_hora DESC LIMIT ?";
        try (Connection connection = connect(); PreparedStatement query = connection.prepareStatement(sql)) {
            int index = 1;
            if (pacienteId > 0) {
                query.setLong(index++, pacienteId);
            }
            query.setInt(index, Math.min(Math.max(limite, 1), 500));
            try (ResultSet rows = query.executeQuery()) {
                List<Registro> registros = new ArrayList<>();
                while (rows.next()) {
                    registros.add(registro(rows));
                }
                return registros;
            }
        }
    }

    private static Registro registro(ResultSet rows) throws SQLException {
        return new Registro(rows.getLong("id"), rows.getLong("paciente_id"), rows.getString("nombre"),
                LocalDateTime.parse(rows.getString("fecha_hora")), nullableDouble(rows, "peso"),
                nullableDouble(rows, "temperatura"), nullableInteger(rows, "frecuencia_cardiaca"),
                nullableInteger(rows, "saturacion_oxigeno"), nullableDouble(rows, "glucosa"),
                rows.getString("presion_arterial"), rows.getString("tratamiento"),
                rows.getString("observaciones"), rows.getString("usuario"));
    }

    private static void setNullable(PreparedStatement statement, int index, Object value) throws SQLException {
        if (value == null) {
            statement.setNull(index, java.sql.Types.NULL);
        } else {
            statement.setObject(index, value);
        }
    }

    private static Double nullableDouble(ResultSet rows, String column) throws SQLException {
        double value = rows.getDouble(column);
        return rows.wasNull() ? null : value;
    }

    private static Integer nullableInteger(ResultSet rows, String column) throws SQLException {
        int value = rows.getInt(column);
        return rows.wasNull() ? null : value;
    }

    private static String limitar(String value, int max) {
        String text = value == null ? "" : value.trim();
        return text.length() <= max ? text : text.substring(0, max);
    }
}
