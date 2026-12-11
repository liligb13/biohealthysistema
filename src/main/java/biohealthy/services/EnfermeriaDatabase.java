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

public class EnfermeriaDatabase {
    private final String jdbcUrl;
    private final ObjectMapper json = new ObjectMapper();

    public record Registro(long id, long pacienteId, String paciente, LocalDateTime fechaHora, Double peso,
            Double temperatura, Integer frecuenciaCardiaca, Integer saturacionOxigeno, Double glucosa,
            String presionArterial, String tratamiento, String observaciones, String tipo,
            Map<String, String> datos, String usuario) {

        public String dato(String nombre) {
            return datos.getOrDefault(nombre, "");
        }

        public String tipoTexto() {
            return switch (tipo) {
                case "SIGNOS_VITALES" -> "Bitácora de signos vitales";
                case "OZONO_MENOR" -> "Bitácora ozono menor";
                case "OZONO_MAYOR" -> "Bitácora ozono mayor";
                case "HOJA_ENFERMERIA" -> "Hoja de enfermería BH-F12";
                default -> "Registro de enfermería";
            };
        }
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
            agregarColumnasFormato(statement);
            statement.execute("CREATE INDEX IF NOT EXISTS ix_hojas_enfermeria_paciente "
                    + "ON hojas_enfermeria(paciente_id, fecha_hora DESC)");
        }
    }

    private static void agregarColumnasFormato(Statement statement) throws SQLException {
        boolean tieneTipo;
        boolean tieneDatos;
        try (ResultSet columns = statement.getConnection().getMetaData()
                .getColumns(null, null, "hojas_enfermeria", null)) {
            tieneTipo = false;
            tieneDatos = false;
            while (columns.next()) {
                String nombre = columns.getString("COLUMN_NAME");
                tieneTipo |= "tipo".equalsIgnoreCase(nombre);
                tieneDatos |= "datos_json".equalsIgnoreCase(nombre);
            }
        }
        if (!tieneTipo) {
            statement.execute("ALTER TABLE hojas_enfermeria ADD COLUMN tipo TEXT NOT NULL DEFAULT 'HOJA_ENFERMERIA'");
        }
        if (!tieneDatos) {
            statement.execute("ALTER TABLE hojas_enfermeria ADD COLUMN datos_json TEXT NOT NULL DEFAULT '{}'");
        }
    }

    public long registrar(long pacienteId, LocalDateTime fechaHora, Double peso, Double temperatura,
            Integer frecuenciaCardiaca, Integer saturacionOxigeno, Double glucosa, String presionArterial,
            String tratamiento, String observaciones, String usuario) throws SQLException {
        Map<String, String> datos = new LinkedHashMap<>();
        agregarDato(datos, "peso", peso);
        agregarDato(datos, "temperatura", temperatura);
        agregarDato(datos, "frecuenciaCardiaca", frecuenciaCardiaca);
        agregarDato(datos, "saturacionOxigeno", saturacionOxigeno);
        agregarDato(datos, "glucosa", glucosa);
        datos.put("presionArterial", presionArterial);
        datos.put("tratamiento", tratamiento);
        datos.put("observaciones", observaciones);
        return registrar(pacienteId, fechaHora, "HOJA_ENFERMERIA", datos, usuario);
    }

    public long registrar(long pacienteId, LocalDateTime fechaHora, String tipo, Map<String, String> datos,
            String usuario) throws SQLException {
        Map<String, String> datosLimpios = limpiarDatos(datos);
        String sql = "INSERT INTO hojas_enfermeria(paciente_id,fecha_hora,peso,temperatura,"
                + "frecuencia_cardiaca,saturacion_oxigeno,glucosa,presion_arterial,"
                + "tratamiento,observaciones,tipo,datos_json,usuario) VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?)";
        try (Connection connection = connect();
                PreparedStatement insert = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            insert.setLong(1, pacienteId);
            insert.setString(2, fechaHora.toString());
            setNullable(insert, 3, parseDouble(datosLimpios.get("peso")));
            setNullable(insert, 4, parseDouble(datosLimpios.get("temperatura")));
            setNullable(insert, 5, parseInteger(datosLimpios.get("frecuenciaCardiaca")));
            setNullable(insert, 6, parseInteger(datosLimpios.get("saturacionOxigeno")));
            setNullable(insert, 7, parseDouble(datosLimpios.get("glucosa")));
            insert.setString(8, limitar(datosLimpios.get("presionArterial"), 20));
            insert.setString(9, limitar(datosLimpios.get("tratamiento"), 1000));
            insert.setString(10, limitar(datosLimpios.get("observaciones"), 2000));
            insert.setString(11, tipo);
            insert.setString(12, serializar(datosLimpios));
            insert.setString(13, usuario);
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

    private Registro registro(ResultSet rows) throws SQLException {
        Map<String, String> datos = deserializar(rows.getString("datos_json"));
        if (datos.isEmpty()) {
            agregarDato(datos, "peso", nullableDouble(rows, "peso"));
            agregarDato(datos, "temperatura", nullableDouble(rows, "temperatura"));
            agregarDato(datos, "frecuenciaCardiaca", nullableInteger(rows, "frecuencia_cardiaca"));
            agregarDato(datos, "saturacionOxigeno", nullableInteger(rows, "saturacion_oxigeno"));
            agregarDato(datos, "glucosa", nullableDouble(rows, "glucosa"));
            datos.put("presionArterial", rows.getString("presion_arterial"));
            datos.put("tratamiento", rows.getString("tratamiento"));
            datos.put("observaciones", rows.getString("observaciones"));
        }
        return new Registro(rows.getLong("id"), rows.getLong("paciente_id"), rows.getString("nombre"),
                LocalDateTime.parse(rows.getString("fecha_hora")), nullableDouble(rows, "peso"),
                nullableDouble(rows, "temperatura"), nullableInteger(rows, "frecuencia_cardiaca"),
                nullableInteger(rows, "saturacion_oxigeno"), nullableDouble(rows, "glucosa"),
                rows.getString("presion_arterial"), rows.getString("tratamiento"),
                rows.getString("observaciones"), rows.getString("tipo"), datos, rows.getString("usuario"));
    }

    private static Map<String, String> limpiarDatos(Map<String, String> datos) {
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
            throw new SQLException("No se pudo guardar el detalle del registro de enfermería.", exception);
        }
    }

    private Map<String, String> deserializar(String contenido) throws SQLException {
        try {
            return json.readValue(contenido, new TypeReference<>() {
            });
        } catch (JsonProcessingException exception) {
            throw new SQLException("No se pudo leer el detalle del registro de enfermería.", exception);
        }
    }

    private static void agregarDato(Map<String, String> datos, String nombre, Object valor) {
        if (valor != null) {
            datos.put(nombre, valor.toString());
        }
    }

    private static Double parseDouble(String valor) {
        return valor == null || valor.isBlank() ? null : Double.parseDouble(valor);
    }

    private static Integer parseInteger(String valor) {
        return valor == null || valor.isBlank() ? null : Integer.parseInt(valor);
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
