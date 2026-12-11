package biohealthy.services;

import biohealthy.models.Cita;
import biohealthy.models.Medico;
import biohealthy.models.Paciente;
import biohealthy.models.PacienteForm;
import biohealthy.models.Servicio;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;

public class ClinicaDatabase {
    private final String jdbcUrl;
    private final Path archivo;

    public Path archivo() {
        return archivo;
    }

    private int cambiarFlujoDesde(long citaId, String flujoEstado, String estado, String... estadosOrigen)
            throws SQLException {
        String marcadores = String.join(",", java.util.Collections.nCopies(estadosOrigen.length, "?"));
        try (Connection connection = connect(); PreparedStatement statement = connection.prepareStatement(
                "UPDATE citas SET estado=?,flujo_estado=? WHERE id=? AND flujo_estado IN (" + marcadores + ")")) {
            statement.setString(1, estado);
            statement.setString(2, flujoEstado);
            statement.setLong(3, citaId);
            for (int i = 0; i < estadosOrigen.length; i++) {
                statement.setString(4 + i, estadosOrigen[i]);
            }
            return statement.executeUpdate();
        }
    }

    public ClinicaDatabase() throws SQLException, java.io.IOException {
        this(Path.of(System.getProperty("user.dir"), "data", "biohealthy.db"));
    }

    public ClinicaDatabase(Path archivo) throws SQLException, java.io.IOException {
        Files.createDirectories(archivo.toAbsolutePath().getParent());
        this.archivo = archivo.toAbsolutePath();
        jdbcUrl = "jdbc:sqlite:" + this.archivo;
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
        try (Connection c = connect(); Statement s = c.createStatement()) {
            s.execute("CREATE TABLE IF NOT EXISTS pacientes ("
                    + "id INTEGER PRIMARY KEY AUTOINCREMENT,"
                    + "nombre TEXT NOT NULL, direccion TEXT NOT NULL DEFAULT '',"
                    + "telefono TEXT NOT NULL, correo TEXT NOT NULL DEFAULT '',"
                    + "nacimiento TEXT, notas TEXT NOT NULL DEFAULT '',"
                    + "creado TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP)");
            s.execute("CREATE TABLE IF NOT EXISTS medicos ("
                    + "id INTEGER PRIMARY KEY AUTOINCREMENT,"
                    + "nombre TEXT NOT NULL UNIQUE, cedula TEXT NOT NULL DEFAULT '',"
                    + "color TEXT NOT NULL CHECK(color GLOB '#[0-9A-Fa-f][0-9A-Fa-f][0-9A-Fa-f][0-9A-Fa-f][0-9A-Fa-f][0-9A-Fa-f]'),"
                    + "activo INTEGER NOT NULL DEFAULT 1)");
            s.execute("CREATE TABLE IF NOT EXISTS servicios ("
                    + "id INTEGER PRIMARY KEY AUTOINCREMENT,"
                    + "nombre TEXT NOT NULL UNIQUE,"
                    + "precio_centavos INTEGER NOT NULL CHECK(precio_centavos >= 0),"
                    + "activo INTEGER NOT NULL DEFAULT 1)");
            agregarColumnasDeComision(c);
            agregarFormatoEnfermeria(c);
            s.execute("CREATE TABLE IF NOT EXISTS citas ("
                    + "id INTEGER PRIMARY KEY AUTOINCREMENT,"
                    + "paciente_id INTEGER NOT NULL REFERENCES pacientes(id),"
                    + "medico_id INTEGER NOT NULL REFERENCES medicos(id),"
                    + "servicio_id INTEGER NOT NULL REFERENCES servicios(id),"
                    + "fecha_hora TEXT NOT NULL,"
                    + "estado TEXT NOT NULL DEFAULT 'PENDIENTE' CHECK(estado IN ('PENDIENTE','CONFIRMADA','CANCELADA')),"
                    + "notas TEXT NOT NULL DEFAULT '',"
                    + "creada TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP)");
            agregarFlujoCitas(c);
            s.execute("CREATE TABLE IF NOT EXISTS cita_servicios ("
                    + "cita_id INTEGER NOT NULL REFERENCES citas(id) ON DELETE CASCADE,"
                    + "servicio_id INTEGER NOT NULL REFERENCES servicios(id),"
                    + "posicion INTEGER NOT NULL,"
                    + "PRIMARY KEY(cita_id, servicio_id))");
            migrarServiciosDeCitas(c);
            s.execute("CREATE UNIQUE INDEX IF NOT EXISTS ux_citas_medico_hora ON citas(medico_id, fecha_hora) "
                    + "WHERE estado <> 'CANCELADA'");
            s.execute("CREATE INDEX IF NOT EXISTS ix_citas_fecha ON citas(fecha_hora)");
            s.execute("CREATE INDEX IF NOT EXISTS ix_pacientes_nombre ON pacientes(nombre COLLATE NOCASE)");
        }
        sembrar();
    }

    private void agregarFlujoCitas(Connection connection) throws SQLException {
        boolean existe = false;
        try (Statement statement = connection.createStatement();
                ResultSet columns = statement.executeQuery("PRAGMA table_info(citas)")) {
            while (columns.next()) {
                existe |= "flujo_estado".equalsIgnoreCase(columns.getString("name"));
            }

        }
        if (!existe) {
            try (Statement statement = connection.createStatement()) {
                statement.execute("ALTER TABLE citas ADD COLUMN flujo_estado TEXT NOT NULL DEFAULT 'PENDIENTE' "
                        + "CHECK(flujo_estado IN ('PENDIENTE','CONFIRMADA','POR_PREPARAR',"
                        + "'PREPARADO','POR_COBRAR','COBRADA','CANCELADA'))");
                statement.execute("UPDATE citas SET flujo_estado=CASE WHEN estado='CANCELADA' THEN 'CANCELADA' "
                        + "WHEN estado='CONFIRMADA' THEN 'CONFIRMADA' ELSE 'PENDIENTE' END");
            }
        }
    }

    private void migrarServiciosDeCitas(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute("INSERT OR IGNORE INTO cita_servicios(cita_id, servicio_id, posicion) "
                    + "SELECT id, servicio_id, 0 FROM citas");
        }
    }

    private void agregarColumnasDeComision(Connection c) throws SQLException {
        boolean existe = false;
        try (Statement s = c.createStatement(); ResultSet r = s.executeQuery("PRAGMA table_info(servicios)")) {
            while (r.next()) {
                existe |= "comision_tipo".equalsIgnoreCase(r.getString("name"));
            }
        }
        if (existe) {
            return;
        }
        try (Statement s = c.createStatement()) {
            s.execute("ALTER TABLE servicios ADD COLUMN comision_tipo TEXT NOT NULL DEFAULT 'NINGUNA' "
                    + "CHECK(comision_tipo IN ('NINGUNA','FIJA','PORCENTAJE'))");
            s.execute("ALTER TABLE servicios ADD COLUMN comision_valor INTEGER NOT NULL DEFAULT 0 CHECK(comision_valor >= 0)");
            s.execute("UPDATE servicios SET comision_tipo='PORCENTAJE', comision_valor=4000 WHERE nombre='Ozono menor'");
            s.execute("UPDATE servicios SET comision_tipo='FIJA', comision_valor=60000 WHERE nombre LIKE 'Ozono mayor%'");
        }
    }

    private void agregarFormatoEnfermeria(Connection connection) throws SQLException {
        boolean existe = false;
        try (Statement statement = connection.createStatement();
                ResultSet columns = statement.executeQuery("PRAGMA table_info(servicios)")) {
            while (columns.next()) {
                existe |= "formato_enfermeria".equalsIgnoreCase(columns.getString("name"));
            }
        }
        try (Statement statement = connection.createStatement()) {
            if (!existe) {
                statement.execute("ALTER TABLE servicios ADD COLUMN formato_enfermeria TEXT NOT NULL "
                        + "DEFAULT 'SIN_FORMATO' CHECK(formato_enfermeria IN "
                        + "('SIN_FORMATO','SIGNOS_VITALES','OZONO_MENOR','OZONO_MAYOR','HOJA_ENFERMERIA'))");
            }
            statement.execute("UPDATE servicios SET formato_enfermeria=CASE "
                    + "WHEN lower(nombre) LIKE '%ozono menor%' THEN 'OZONO_MENOR' "
                    + "WHEN lower(nombre) LIKE '%ozono mayor%' THEN 'OZONO_MAYOR' "
                    + "WHEN lower(nombre) LIKE '%consulta%' THEN 'HOJA_ENFERMERIA' "
                    + "ELSE 'SIN_FORMATO' END "
                    + "WHERE formato_enfermeria='SIN_FORMATO'");
        }
    }

    private void sembrar() throws SQLException {
        try (Connection c = connect()) {
            if (vacia(c, "medicos")) {
                insertarMedico(c, "Dr. Marco Antonio Gasque Núñez", "1706540", "#2679D5");
                insertarMedico(c, "Dr. Gabriel Covarrubias Valdenegro", "876121", "#E67E22");
            }
            if (vacia(c, "servicios")) {
                insertarServicio(c, "Vacuna", 50000, "NINGUNA", 0, Servicio.SIN_FORMATO);
                insertarServicio(c, "Ozono menor", 100000, "PORCENTAJE", 4000, Servicio.OZONO_MENOR);
                insertarServicio(c, "Ozono mayor", 220000, "FIJA", 60000, Servicio.OZONO_MAYOR);
                insertarServicio(c, "Ozono mayor (directo)", 150000, "FIJA", 60000, Servicio.OZONO_MAYOR);
                insertarServicio(c, "Consulta", 100000, "NINGUNA", 0, Servicio.HOJA_ENFERMERIA);
                insertarServicio(c, "Consulta pediátrica", 50000, "NINGUNA", 0, Servicio.HOJA_ENFERMERIA);
            }
            actualizarCatalogo(c);
        }
    }

    private static void actualizarCatalogo(Connection c) throws SQLException {
        String sql = "INSERT INTO servicios(nombre, precio_centavos, comision_tipo, comision_valor,"
                + "formato_enfermeria, activo) VALUES(?, ?, ?, ?, ?, 1) "
                + "ON CONFLICT(nombre) DO UPDATE SET precio_centavos=excluded.precio_centavos,"
                + "activo=1";
        try (PreparedStatement p = c.prepareStatement(sql)) {
            actualizarServicio(p, "Vacuna", 50000, "NINGUNA", 0, Servicio.SIN_FORMATO);
            actualizarServicio(p, "Ozono menor", 100000, "PORCENTAJE", 4000, Servicio.OZONO_MENOR);
            actualizarServicio(p, "Ozono mayor", 220000, "FIJA", 60000, Servicio.OZONO_MAYOR);
            actualizarServicio(p, "Ozono mayor (directo)", 150000, "FIJA", 60000, Servicio.OZONO_MAYOR);
            actualizarServicio(p, "Consulta", 100000, "NINGUNA", 0, Servicio.HOJA_ENFERMERIA);
            actualizarServicio(p, "Consulta pediátrica", 50000, "NINGUNA", 0, Servicio.HOJA_ENFERMERIA);
            p.executeBatch();
        }
    }

    private static void actualizarServicio(PreparedStatement statement, String nombre, long precio,
            String comisionTipo, long comisionValor, String formato) throws SQLException {
        statement.setString(1, nombre);
        statement.setLong(2, precio);
        statement.setString(3, comisionTipo);
        statement.setLong(4, comisionValor);
        statement.setString(5, formato);
        statement.addBatch();
    }

    private static boolean vacia(Connection c, String tabla) throws SQLException {
        try (Statement s = c.createStatement(); ResultSet r = s.executeQuery("SELECT COUNT(*) FROM " + tabla)) {
            return r.next() && r.getInt(1) == 0;
        }
    }

    private static void insertarMedico(Connection c, String nombre, String cedula, String color) throws SQLException {
        try (PreparedStatement p = c.prepareStatement("INSERT INTO medicos(nombre, cedula, color) VALUES (?,?,?)")) {
            p.setString(1, nombre);
            p.setString(2, cedula);
            p.setString(3, color);
            p.executeUpdate();
        }
    }

    private static void insertarServicio(Connection c, String nombre, long centavos, String tipo, long valor,
            String formato)
            throws SQLException {
        try (PreparedStatement p = c.prepareStatement(
                "INSERT INTO servicios(nombre, precio_centavos, comision_tipo, comision_valor,"
                        + "formato_enfermeria) VALUES(?,?,?,?,?)")) {
            p.setString(1, nombre);
            p.setLong(2, centavos);
            p.setString(3, tipo);
            p.setLong(4, valor);
            p.setString(5, formato);
            p.executeUpdate();
        }
    }

    public long crearPaciente(PacienteForm f) throws SQLException {
        try (Connection c = connect();
                PreparedStatement p = c.prepareStatement(
                        "INSERT INTO pacientes(nombre, direccion, telefono, correo, nacimiento, notas) VALUES (?,?,?,?,?,?)",
                        Statement.RETURN_GENERATED_KEYS)) {
            rellenar(p, f);
            p.executeUpdate();
            try (ResultSet keys = p.getGeneratedKeys()) {
                keys.next();
                return keys.getLong(1);
            }
        }
    }

    public void actualizarPaciente(long id, PacienteForm f) throws SQLException {
        try (Connection c = connect();
                PreparedStatement p = c.prepareStatement(
                        "UPDATE pacientes SET nombre=?, direccion=?, telefono=?, correo=?, nacimiento=?, notas=? WHERE id=?")) {
            rellenar(p, f);
            p.setLong(7, id);
            p.executeUpdate();
        }
    }

    private static void rellenar(PreparedStatement p, PacienteForm f) throws SQLException {
        p.setString(1, f.getNombre());
        p.setString(2, f.getDireccion());
        p.setString(3, f.getTelefono());
        p.setString(4, f.getCorreo());
        LocalDate nacimiento = f.fechaNacimiento();
        p.setString(5, nacimiento == null ? null : nacimiento.toString());
        p.setString(6, f.getNotas());
    }

    public Optional<Paciente> buscarPaciente(long id) throws SQLException {
        try (Connection c = connect(); PreparedStatement p = c.prepareStatement("SELECT * FROM pacientes WHERE id=?")) {
            p.setLong(1, id);
            try (ResultSet r = p.executeQuery()) {
                return r.next() ? Optional.of(paciente(r)) : Optional.empty();
            }
        }
    }

    public List<Paciente> listarPacientes(String texto, int limite) throws SQLException {
        String q = texto == null ? "" : texto.trim();
        String sql = "SELECT * FROM pacientes ";
        boolean filtra = !q.isEmpty();
        if (filtra) {
            sql += "WHERE nombre LIKE ? ESCAPE '\\' OR telefono LIKE ? ESCAPE '\\' OR id = ? ";
        }
        sql += "ORDER BY " + (filtra ? "nombre COLLATE NOCASE" : "id DESC") + " LIMIT ?";
        try (Connection c = connect(); PreparedStatement p = c.prepareStatement(sql)) {
            int i = 1;
            if (filtra) {
                String patron = "%" + q.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
                p.setString(i++, patron);
                p.setString(i++, patron);
                p.setLong(i++, q.matches("\\d{1,9}") ? Long.parseLong(q) : -1);
            }
            p.setInt(i, limite);
            List<Paciente> lista = new ArrayList<>();
            try (ResultSet r = p.executeQuery()) {
                while (r.next()) {
                    lista.add(paciente(r));
                }
            }
            return lista;
        }
    }

    public int totalPacientes() throws SQLException {
        try (Connection c = connect(); Statement s = c.createStatement();
                ResultSet r = s.executeQuery("SELECT COUNT(*) FROM pacientes")) {
            return r.next() ? r.getInt(1) : 0;
        }
    }

    private static Paciente paciente(ResultSet r) throws SQLException {
        String nacimiento = r.getString("nacimiento");
        return new Paciente(r.getLong("id"), r.getString("nombre"), r.getString("direccion"),
                r.getString("telefono"), r.getString("correo"),
                nacimiento == null ? null : LocalDate.parse(nacimiento), r.getString("notas"));
    }

    public List<Medico> medicosActivos() throws SQLException {
        List<Medico> lista = new ArrayList<>();
        try (Connection c = connect(); Statement s = c.createStatement();
                ResultSet r = s.executeQuery("SELECT * FROM medicos WHERE activo=1 ORDER BY id")) {
            while (r.next()) {
                lista.add(new Medico(r.getLong("id"), r.getString("nombre"), r.getString("cedula"), r.getString("color"), true));
            }
        }
        return lista;
    }

    public List<Servicio> serviciosActivos() throws SQLException {
        return servicios(true);
    }

    public List<Servicio> todosServicios() throws SQLException {
        return servicios(false);
    }

    private List<Servicio> servicios(boolean soloActivos) throws SQLException {
        List<Servicio> lista = new ArrayList<>();
        try (Connection c = connect(); Statement s = c.createStatement();
                ResultSet r = s.executeQuery("SELECT * FROM servicios "
                        + (soloActivos ? "WHERE activo=1 " : "") + "ORDER BY activo DESC, id")) {
            while (r.next()) {
                lista.add(new Servicio(r.getLong("id"), r.getString("nombre"), r.getLong("precio_centavos"),
                        r.getString("comision_tipo"), r.getLong("comision_valor"),
                        r.getString("formato_enfermeria"), r.getInt("activo") == 1));
            }
        }
        return lista;
    }

    public Optional<Servicio> buscarServicio(long id) throws SQLException {
        return todosServicios().stream().filter(s -> s.id() == id).findFirst();
    }

    public boolean crearServicio(String nombre, long precio, String tipo, long valor, String formato)
            throws SQLException {
        try (Connection c = connect()) {
            insertarServicio(c, nombre, precio, tipo, valor, formato);
            return true;
        } catch (SQLException e) {
            if (e.getMessage() != null && e.getMessage().contains("UNIQUE")) {
                return false;
            }
            throw e;
        }
    }

    public boolean guardarServicio(long id, String nombre, long precio, String tipo, long valor,
            String formato, boolean activo)
            throws SQLException {
        try (Connection c = connect();
                PreparedStatement p = c.prepareStatement("UPDATE servicios SET nombre=?, precio_centavos=?, "
                        + "comision_tipo=?, comision_valor=?, formato_enfermeria=?, activo=? WHERE id=?")) {
            p.setString(1, nombre);
            p.setLong(2, precio);
            p.setString(3, tipo);
            p.setLong(4, valor);
            p.setString(5, formato);
            p.setInt(6, activo ? 1 : 0);
            p.setLong(7, id);
            return p.executeUpdate() == 1;
        } catch (SQLException e) {
            if (e.getMessage() != null && e.getMessage().contains("UNIQUE")) {
                return false;
            }
            throw e;
        }
    }

    public List<Medico> todosMedicos() throws SQLException {
        List<Medico> lista = new ArrayList<>();
        try (Connection c = connect(); Statement s = c.createStatement();
                ResultSet r = s.executeQuery("SELECT * FROM medicos ORDER BY activo DESC, id")) {
            while (r.next()) {
                lista.add(new Medico(r.getLong("id"), r.getString("nombre"), r.getString("cedula"),
                        r.getString("color"), r.getInt("activo") == 1));
            }
        }
        return lista;
    }

    public boolean guardarMedico(long id, String nombre, String cedula, String color, boolean activo)
            throws SQLException {
        try (Connection c = connect();
                PreparedStatement p = c.prepareStatement(
                        "UPDATE medicos SET nombre=?, cedula=?, color=?, activo=? WHERE id=?")) {
            p.setString(1, nombre);
            p.setString(2, cedula);
            p.setString(3, color);
            p.setInt(4, activo ? 1 : 0);
            p.setLong(5, id);
            return p.executeUpdate() == 1;
        } catch (SQLException e) {
            if (e.getMessage() != null && e.getMessage().contains("UNIQUE")) {
                return false;
            }
            throw e;
        }
    }

    public boolean crearMedico(String nombre, String cedula, String color) throws SQLException {
        try (Connection c = connect()) {
            insertarMedico(c, nombre, cedula, color);
            return true;
        } catch (SQLException e) {
            if (e.getMessage() != null && e.getMessage().contains("UNIQUE")) {
                return false;
            }
            throw e;
        }
    }

    private static final String SELECT_CITAS = "SELECT c.id, c.paciente_id, p.nombre AS pnombre, p.telefono AS ptel, "
            + "c.medico_id, m.nombre AS mnombre, m.color AS mcolor, c.servicio_id, s.nombre AS snombre, "
            + "s.formato_enfermeria, c.fecha_hora, c.estado, c.flujo_estado, c.notas FROM citas c "
            + "JOIN pacientes p ON p.id=c.paciente_id JOIN medicos m ON m.id=c.medico_id "
            + "JOIN servicios s ON s.id=c.servicio_id ";

    public long crearCita(long pacienteId, long medicoId, long servicioId, LocalDateTime fechaHora, String notas)
            throws SQLException {
        return crearCita(pacienteId, medicoId, List.of(servicioId), fechaHora, notas);
    }

    public long crearCita(long pacienteId, long medicoId, List<Long> servicioIds, LocalDateTime fechaHora,
            String notas) throws SQLException {
        List<Long> servicios = new ArrayList<>(new LinkedHashSet<>(servicioIds));
        if (servicios.isEmpty()) {
            throw new IllegalArgumentException("Selecciona al menos un servicio.");
        }
        try (Connection c = connect()) {
            c.setAutoCommit(false);
            try {
                long id;
                try (PreparedStatement p = c.prepareStatement(
                        "INSERT INTO citas(paciente_id, medico_id, servicio_id, fecha_hora, notas) VALUES (?,?,?,?,?)",
                        Statement.RETURN_GENERATED_KEYS)) {
                    p.setLong(1, pacienteId);
                    p.setLong(2, medicoId);
                    p.setLong(3, servicios.get(0));
                    p.setString(4, fechaHora.withSecond(0).withNano(0).toString());
                    p.setString(5, notas == null ? "" : notas);
                    p.executeUpdate();
                    try (ResultSet keys = p.getGeneratedKeys()) {
                        keys.next();
                        id = keys.getLong(1);
                    }
                }
                try (PreparedStatement p = c.prepareStatement(
                        "INSERT INTO cita_servicios(cita_id, servicio_id, posicion) VALUES (?,?,?)")) {
                    for (int i = 0; i < servicios.size(); i++) {
                        p.setLong(1, id);
                        p.setLong(2, servicios.get(i));
                        p.setInt(3, i);
                        p.addBatch();
                    }
                    p.executeBatch();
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

    public Optional<Cita> buscarCita(long id) throws SQLException {
        try (Connection c = connect(); PreparedStatement p = c.prepareStatement(SELECT_CITAS + "WHERE c.id=?")) {
            p.setLong(1, id);
            try (ResultSet r = p.executeQuery()) {
                return r.next() ? Optional.of(cita(c, r)) : Optional.empty();
            }
        }
    }

    public List<Cita> citasEntre(LocalDate desde, LocalDate hasta, long medicoId) throws SQLException {
        String sql = SELECT_CITAS + "WHERE c.fecha_hora >= ? AND c.fecha_hora < ? AND c.estado <> 'CANCELADA' "
                + (medicoId > 0 ? "AND c.medico_id = ? " : "") + "ORDER BY c.fecha_hora, m.id";
        try (Connection c = connect(); PreparedStatement p = c.prepareStatement(sql)) {
            p.setString(1, desde.atStartOfDay().toString());
            p.setString(2, hasta.atStartOfDay().toString());
            if (medicoId > 0) {
                p.setLong(3, medicoId);
            }
            return leerCitas(c, p);
        }
    }

    public int canceladasEntre(LocalDate desde, LocalDate hasta) throws SQLException {
        try (Connection c = connect();
                PreparedStatement p = c.prepareStatement(
                        "SELECT COUNT(*) FROM citas WHERE estado='CANCELADA' AND fecha_hora >= ? AND fecha_hora < ?")) {
            p.setString(1, desde.atStartOfDay().toString());
            p.setString(2, hasta.atStartOfDay().toString());
            try (ResultSet r = p.executeQuery()) {
                return r.next() ? r.getInt(1) : 0;
            }
        }
    }

    public List<Cita> citasDelDia(LocalDate dia) throws SQLException {
        return citasEntre(dia, dia.plusDays(1), 0);
    }

    public List<Cita> citasDePaciente(long pacienteId) throws SQLException {
        try (Connection c = connect();
                PreparedStatement p = c.prepareStatement(SELECT_CITAS + "WHERE c.paciente_id=? ORDER BY c.fecha_hora DESC LIMIT 30")) {
            p.setLong(1, pacienteId);
            return leerCitas(c, p);
        }
    }

    public int cambiarEstado(long citaId, String estado, String flujoEstado) throws SQLException {
        try (Connection c = connect(); PreparedStatement p = c.prepareStatement(
                "UPDATE citas SET estado=?,flujo_estado=? WHERE id=?")) {
            p.setString(1, estado);
            p.setString(2, flujoEstado);
            p.setLong(3, citaId);
            return p.executeUpdate();
        }
    }

    private int cambiarFlujo(long citaId, String flujoEstado, String estado) throws SQLException {
        try (Connection c = connect(); PreparedStatement p = c.prepareStatement(
                "UPDATE citas SET estado=?,flujo_estado=? WHERE id=? AND estado<> 'CANCELADA'")) {
            p.setString(1, estado);
            p.setString(2, flujoEstado);
            p.setLong(3, citaId);
            return p.executeUpdate();
        }
    }

    public int confirmarCita(long id) throws SQLException {
        return cambiarEstado(id, "CONFIRMADA", "CONFIRMADA");
    }

    public int cancelarCita(long id) throws SQLException {
        return cambiarEstado(id, "CANCELADA", "CANCELADA");
    }

    public int marcarPorPreparar(long id) throws SQLException {
        return cambiarFlujoDesde(id, "POR_PREPARAR", "CONFIRMADA", "CONFIRMADA");
    }

    public int avanzarDespuesDeNota(long id, boolean requierePreparacion) throws SQLException {
        return requierePreparacion ? marcarPorPreparar(id) : marcarPorCobrar(id);
    }

    public int marcarPreparado(long id) throws SQLException {
        return cambiarFlujo(id, "PREPARADO", "CONFIRMADA");
    }

    public int iniciarTratamiento(long id) throws SQLException {
        return cambiarFlujoDesde(id, "PREPARADO", "CONFIRMADA", "POR_PREPARAR");
    }

    public int marcarPorCobrar(long id) throws SQLException {
        return cambiarFlujoDesde(id, "POR_COBRAR", "CONFIRMADA",
                "CONFIRMADA", "POR_PREPARAR", "PREPARADO");
    }

    public int marcarCobrada(long id) throws SQLException {
        return cambiarFlujoDesde(id, "COBRADA", "CONFIRMADA", "POR_COBRAR");
    }

    private static List<Cita> leerCitas(Connection c, PreparedStatement p) throws SQLException {
        List<Cita> lista = new ArrayList<>();
        try (ResultSet r = p.executeQuery()) {
            while (r.next()) {
                lista.add(cita(c, r));
            }
        }
        return lista;
    }

    private static Cita cita(Connection c, ResultSet r) throws SQLException {
        long citaId = r.getLong("id");
        List<Servicio> servicios = new ArrayList<>();
        try (PreparedStatement p = c.prepareStatement(
                "SELECT s.* FROM cita_servicios cs JOIN servicios s ON s.id=cs.servicio_id "
                        + "WHERE cs.cita_id=? ORDER BY cs.posicion")) {
            p.setLong(1, citaId);
            try (ResultSet rows = p.executeQuery()) {
                while (rows.next()) {
                    servicios.add(new Servicio(rows.getLong("id"), rows.getString("nombre"),
                            rows.getLong("precio_centavos"), rows.getString("comision_tipo"),
                            rows.getLong("comision_valor"), rows.getString("formato_enfermeria"),
                            rows.getInt("activo") == 1));
                }
            }
        }
        return new Cita(r.getLong("id"), r.getLong("paciente_id"), r.getString("pnombre"), r.getString("ptel"),
                r.getLong("medico_id"), r.getString("mnombre"), r.getString("mcolor"), r.getLong("servicio_id"),
                r.getString("snombre"), r.getString("formato_enfermeria"),
                LocalDateTime.parse(r.getString("fecha_hora")), r.getString("estado"),
                r.getString("flujo_estado"), r.getString("notas"), List.copyOf(servicios));
    }
}
