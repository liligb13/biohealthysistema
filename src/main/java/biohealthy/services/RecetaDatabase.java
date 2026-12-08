package biohealthy.services;

import biohealthy.models.Clinica;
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
import java.util.Optional;

public class RecetaDatabase {
    public record Receta(long id, long pacienteId, String pacienteNombre, LocalDate nacimiento, String sexo,
            boolean alergia, String alergias, long medicoId, String medicoNombre, String cedula,
            String especialidad, String cedulaEstatal, LocalDate fecha, String indicaciones,
            String creadoPor, LocalDateTime creadoEn) {
    }

    private final String jdbcUrl;

    public RecetaDatabase(ClinicaDatabase base) throws SQLException {
        jdbcUrl = "jdbc:sqlite:" + base.archivo();
        try (Connection c = connect(); Statement s = c.createStatement()) {
            s.execute("CREATE TABLE IF NOT EXISTS recetas ("
                    + "id INTEGER PRIMARY KEY AUTOINCREMENT,"
                    + "paciente_id INTEGER NOT NULL REFERENCES pacientes(id),"
                    + "medico_id INTEGER NOT NULL REFERENCES medicos(id),"
                    + "medico_nombre TEXT NOT NULL,"
                    + "cedula TEXT NOT NULL DEFAULT '',"
                    + "especialidad TEXT NOT NULL DEFAULT '',"
                    + "cedula_estatal TEXT NOT NULL DEFAULT '',"
                    + "fecha TEXT NOT NULL,"
                    + "nacimiento TEXT,"
                    + "sexo TEXT NOT NULL CHECK(sexo IN ('F','M','O')),"
                    + "alergia INTEGER NOT NULL CHECK(alergia IN (0,1)),"
                    + "alergias TEXT NOT NULL DEFAULT '',"
                    + "indicaciones TEXT NOT NULL,"
                    + "creado_por TEXT NOT NULL,"
                    + "creado_en TEXT NOT NULL)");
            s.execute("CREATE INDEX IF NOT EXISTS ix_recetas_fecha ON recetas(fecha)");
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

    public long registrar(long pacienteId, long medicoId, String medicoNombre, String cedula, String especialidad,
            String cedulaEstatal, LocalDate fecha, LocalDate nacimiento, String sexo, boolean alergia,
            String alergias, String indicaciones, String usuario) throws SQLException {
        String sql = "INSERT INTO recetas(paciente_id,medico_id,medico_nombre,cedula,especialidad,cedula_estatal,"
                + "fecha,nacimiento,sexo,alergia,alergias,indicaciones,creado_por,creado_en) "
                + "VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?)";
        try (Connection c = connect(); PreparedStatement p = c.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            p.setLong(1, pacienteId);
            p.setLong(2, medicoId);
            p.setString(3, medicoNombre);
            p.setString(4, cedula);
            p.setString(5, especialidad);
            p.setString(6, cedulaEstatal);
            p.setString(7, fecha.toString());
            p.setString(8, nacimiento == null ? null : nacimiento.toString());
            p.setString(9, sexo);
            p.setInt(10, alergia ? 1 : 0);
            p.setString(11, alergias);
            p.setString(12, indicaciones);
            p.setString(13, usuario);
            p.setString(14, LocalDateTime.now(Clinica.ZONA).withNano(0).toString());
            p.executeUpdate();
            try (ResultSet keys = p.getGeneratedKeys()) {
                if (!keys.next()) {
                    throw new SQLException("No se pudo guardar la receta.");
                }
                return keys.getLong(1);
            }
        }
    }

    public Optional<Receta> buscar(long id) throws SQLException {
        try (Connection c = connect(); PreparedStatement p = c.prepareStatement(select() + "WHERE r.id=?")) {
            p.setLong(1, id);
            try (ResultSet r = p.executeQuery()) {
                return r.next() ? Optional.of(receta(r)) : Optional.empty();
            }
        }
    }

    public List<Receta> recientes(int limite) throws SQLException {
        try (Connection c = connect(); PreparedStatement p = c.prepareStatement(
                select() + "ORDER BY r.fecha DESC,r.id DESC LIMIT ?")) {
            p.setInt(1, Math.min(Math.max(limite, 1), 200));
            List<Receta> recetas = new ArrayList<>();
            try (ResultSet r = p.executeQuery()) {
                while (r.next()) {
                    recetas.add(receta(r));
                }
            }
            return recetas;
        }
    }

    private static String select() {
        return "SELECT r.id,r.paciente_id,p.nombre AS paciente,r.nacimiento,r.sexo,r.alergia,r.alergias,"
                + "r.medico_id,r.medico_nombre,r.cedula,r.especialidad,r.cedula_estatal,r.fecha,r.indicaciones,"
                + "r.creado_por,r.creado_en FROM recetas r JOIN pacientes p ON p.id=r.paciente_id ";
    }

    private static Receta receta(ResultSet r) throws SQLException {
        String nacimiento = r.getString("nacimiento");
        return new Receta(r.getLong("id"), r.getLong("paciente_id"), r.getString("paciente"),
                nacimiento == null ? null : LocalDate.parse(nacimiento), r.getString("sexo"),
                r.getInt("alergia") == 1, r.getString("alergias"), r.getLong("medico_id"),
                r.getString("medico_nombre"), r.getString("cedula"), r.getString("especialidad"),
                r.getString("cedula_estatal"), LocalDate.parse(r.getString("fecha")),
                r.getString("indicaciones"), r.getString("creado_por"),
                LocalDateTime.parse(r.getString("creado_en")));
    }
}
