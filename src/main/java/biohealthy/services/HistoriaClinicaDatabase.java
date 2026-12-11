package biohealthy.services;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class HistoriaClinicaDatabase {
    public record Nota(long id, long pacienteId, String tipo, LocalDateTime fechaHora, String usuario,
            Map<String, String> datos) {
        public String dato(String nombre) {
            return datos.getOrDefault(nombre, "");
        }

        public String tipoTexto() {
            return "HISTORIA_CLINICA".equals(tipo) ? "Historia clínica BH-F04" : "Nota de evolución BH-F05";
        }
    }

    private final String jdbcUrl;
    private final ObjectMapper json = new ObjectMapper();

    public HistoriaClinicaDatabase(ClinicaDatabase clinica) throws SQLException {
        jdbcUrl = "jdbc:sqlite:" + clinica.archivo();
        try (Connection connection = connect(); Statement statement = connection.createStatement()) {
            statement.execute("CREATE TABLE IF NOT EXISTS notas_clinicas ("
                    + "id INTEGER PRIMARY KEY AUTOINCREMENT,"
                    + "paciente_id INTEGER NOT NULL REFERENCES pacientes(id),"
                    + "tipo TEXT NOT NULL CHECK(tipo IN ('HISTORIA_CLINICA','NOTA_EVOLUCION')),"
                    + "fecha_hora TEXT NOT NULL,"
                    + "datos_json TEXT NOT NULL,"
                    + "usuario TEXT NOT NULL)");
            statement.execute("CREATE INDEX IF NOT EXISTS ix_notas_clinicas_paciente "
                    + "ON notas_clinicas(paciente_id,fecha_hora DESC)");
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

    public long registrar(long pacienteId, String tipo, LocalDateTime fechaHora,
            Map<String, String> datos, String usuario) throws SQLException {
        if (!List.of("HISTORIA_CLINICA", "NOTA_EVOLUCION").contains(tipo)) {
            throw new IllegalArgumentException("Tipo de nota clínica no válido.");
        }
        try (Connection connection = connect(); PreparedStatement insert = connection.prepareStatement(
                "INSERT INTO notas_clinicas(paciente_id,tipo,fecha_hora,datos_json,usuario) VALUES(?,?,?,?,?)",
                Statement.RETURN_GENERATED_KEYS)) {
            insert.setLong(1, pacienteId);
            insert.setString(2, tipo);
            insert.setString(3, fechaHora.withNano(0).toString());
            insert.setString(4, serializar(limpiar(datos)));
            insert.setString(5, usuario);
            insert.executeUpdate();
            try (ResultSet keys = insert.getGeneratedKeys()) {
                keys.next();
                return keys.getLong(1);
            }
        }
    }

    public List<Nota> recientes(long pacienteId, int limite) throws SQLException {
        List<Nota> notas = new ArrayList<>();
        try (Connection connection = connect(); PreparedStatement query = connection.prepareStatement(
                "SELECT * FROM notas_clinicas WHERE paciente_id=? ORDER BY fecha_hora DESC,id DESC LIMIT ?")) {
            query.setLong(1, pacienteId);
            query.setInt(2, Math.min(Math.max(limite, 1), 500));
            try (ResultSet rows = query.executeQuery()) {
                while (rows.next()) {
                    notas.add(new Nota(rows.getLong("id"), rows.getLong("paciente_id"),
                            rows.getString("tipo"), LocalDateTime.parse(rows.getString("fecha_hora")),
                            rows.getString("usuario"), deserializar(rows.getString("datos_json"))));
                }
            }
        }
        return notas;
    }

    private static Map<String, String> limpiar(Map<String, String> datos) {
        Map<String, String> limpio = new LinkedHashMap<>();
        if (datos != null) {
            datos.forEach((nombre, valor) -> limpio.put(nombre, valor == null ? "" : valor.trim()));
        }
        return limpio;
    }

    private String serializar(Map<String, String> datos) throws SQLException {
        try {
            return json.writeValueAsString(datos);
        } catch (JsonProcessingException exception) {
            throw new SQLException("No se pudo guardar la nota clínica.", exception);
        }
    }

    private Map<String, String> deserializar(String datos) throws SQLException {
        try {
            return json.readValue(datos, new TypeReference<>() {
            });
        } catch (JsonProcessingException exception) {
            throw new SQLException("No se pudo leer la nota clínica.", exception);
        }
    }
}
