package biohealthy.services;

import biohealthy.models.Roles;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.text.Normalizer;
import java.util.Arrays;
import java.util.Locale;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

public final class AuthDatabase {
    private static final int PASSWORD_ITERATIONS = 310_000;
    private static final int HASH_BITS = 256;
    private static final int SALT_BYTES = 16;
    private static final int MAX_ATTEMPTS = 5;
    private static final long LOCK_MILLIS = 15 * 60 * 1000L;
    private static final long MAX_TOTP_CLOCK_OFFSET_MILLIS = 60 * 60 * 1000L;
    private static final SecureRandom RANDOM = new SecureRandom();
    private final String jdbcUrl;
    private final SecretCipher cipher;
    private final long totpClockOffsetMillis;

    public enum Result {
        SUCCESS, INVALID, LOCKED
    }

    public AuthDatabase() throws SQLException, java.io.IOException {
        this(0L);
    }

    public AuthDatabase(long totpClockOffsetMillis) throws SQLException, java.io.IOException {
        if (totpClockOffsetMillis < -MAX_TOTP_CLOCK_OFFSET_MILLIS
                || totpClockOffsetMillis > MAX_TOTP_CLOCK_OFFSET_MILLIS) {
            throw new IllegalArgumentException("El desfase del reloj TOTP no puede superar una hora.");
        }
        this.totpClockOffsetMillis = totpClockOffsetMillis;
        Path database = Path.of(System.getProperty("user.dir"), "data", "biohealthy.db");
        Files.createDirectories(database.getParent());
        jdbcUrl = "jdbc:sqlite:" + database.toAbsolutePath();
        cipher = SecretCipher.fromEnvironment();
        initialize();
    }

    private Connection connect() throws SQLException {
        return DriverManager.getConnection(jdbcUrl);
    }

    private void initialize() throws SQLException {
        try (Connection connection = connect(); Statement statement = connection.createStatement()) {
            statement.execute("PRAGMA foreign_keys = ON");
            statement.execute("CREATE TABLE IF NOT EXISTS users ("
                    + "id INTEGER PRIMARY KEY AUTOINCREMENT,"
                    + "username TEXT NOT NULL COLLATE NOCASE UNIQUE,"
                    + "email TEXT NOT NULL COLLATE NOCASE UNIQUE,"
                    + "user_type TEXT NOT NULL CHECK(user_type IN ('ADMIN','RESPONSABLE','MEDICO','ENFERMERA')),"
                    + "password_hash BLOB NOT NULL,"
                    + "password_salt BLOB NOT NULL,"
                    + "totp_secret TEXT NOT NULL,"
                    + "last_totp_step INTEGER NOT NULL DEFAULT -1 CHECK(last_totp_step >= -1),"
                    + "enabled INTEGER NOT NULL DEFAULT 1 CHECK(enabled IN (0,1)),"
                    + "totp_confirmed INTEGER NOT NULL DEFAULT 1 CHECK(totp_confirmed IN (0,1)),"
                    + "password_must_change INTEGER NOT NULL DEFAULT 0 CHECK(password_must_change IN (0,1)),"
                    + "created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP)");
            statement.execute("CREATE TABLE IF NOT EXISTS login_attempts ("
                    + "identifier_hash TEXT PRIMARY KEY,"
                    + "attempts INTEGER NOT NULL DEFAULT 0 CHECK(attempts >= 0),"
                    + "locked_until INTEGER NOT NULL DEFAULT 0)");
            statement.execute("CREATE TABLE IF NOT EXISTS audit_log ("
                    + "id INTEGER PRIMARY KEY AUTOINCREMENT,"
                    + "occurred_at TEXT NOT NULL,"
                    + "event TEXT NOT NULL,"
                    + "username TEXT NOT NULL,"
                    + "ip TEXT NOT NULL,"
                    + "detail TEXT NOT NULL DEFAULT '')");
            addTotpConfirmedColumnIfMissing(connection);
            addPasswordMustChangeColumnIfMissing(connection);
            migrateUserTypes(connection);
            migratePlainTotpSecrets(connection);
        }
    }

    private void addTotpConfirmedColumnIfMissing(Connection connection) throws SQLException {
        boolean exists = false;
        try (Statement statement = connection.createStatement();
                ResultSet columns = statement.executeQuery("PRAGMA table_info(users)")) {
            while (columns.next()) {
                exists |= "totp_confirmed".equalsIgnoreCase(columns.getString("name"));
            }
        }
        if (!exists) {
            try (Statement statement = connection.createStatement()) {
                statement.execute("ALTER TABLE users ADD COLUMN totp_confirmed INTEGER NOT NULL DEFAULT 1 "
                        + "CHECK(totp_confirmed IN (0,1))");
            }
        }
    }

    private void addPasswordMustChangeColumnIfMissing(Connection connection) throws SQLException {
        boolean exists = false;
        try (Statement statement = connection.createStatement();
                ResultSet columns = statement.executeQuery("PRAGMA table_info(users)")) {
            while (columns.next()) {
                exists |= "password_must_change".equalsIgnoreCase(columns.getString("name"));
            }
        }
        if (!exists) {
            try (Statement statement = connection.createStatement()) {
                statement.execute("ALTER TABLE users ADD COLUMN password_must_change INTEGER NOT NULL DEFAULT 0 "
                        + "CHECK(password_must_change IN (0,1))");
            }
        }
    }

    private void migrateUserTypes(Connection connection) throws SQLException {
        String definition = "";
        try (Statement statement = connection.createStatement();
                ResultSet rows = statement.executeQuery("SELECT sql FROM sqlite_master WHERE name='users'")) {
            if (rows.next()) {
                definition = rows.getString(1);
            }
        }
        if (definition.contains("ENFERMERA")) {
            return;
        }
        try (Statement statement = connection.createStatement()) {
            statement.execute("PRAGMA foreign_keys = OFF");
            statement.execute("BEGIN");
            try {
                statement.execute("CREATE TABLE users_new ("
                        + "id INTEGER PRIMARY KEY AUTOINCREMENT,"
                        + "username TEXT NOT NULL COLLATE NOCASE UNIQUE,"
                        + "email TEXT NOT NULL COLLATE NOCASE UNIQUE,"
                        + "user_type TEXT NOT NULL CHECK(user_type IN ('ADMIN','RESPONSABLE','MEDICO','ENFERMERA')),"
                        + "password_hash BLOB NOT NULL,"
                        + "password_salt BLOB NOT NULL,"
                        + "totp_secret TEXT NOT NULL,"
                        + "last_totp_step INTEGER NOT NULL DEFAULT -1 CHECK(last_totp_step >= -1),"
                        + "enabled INTEGER NOT NULL DEFAULT 1 CHECK(enabled IN (0,1)),"
                        + "totp_confirmed INTEGER NOT NULL DEFAULT 1 CHECK(totp_confirmed IN (0,1)),"
                        + "password_must_change INTEGER NOT NULL DEFAULT 0 CHECK(password_must_change IN (0,1)),"
                        + "created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP)");
                statement.execute("INSERT INTO users_new (id,username,email,user_type,password_hash,password_salt,"
                        + "totp_secret,last_totp_step,enabled,totp_confirmed,password_must_change,created_at) "
                        + "SELECT id,username,email,CASE user_type WHEN 'RECEPCION' THEN 'RESPONSABLE' ELSE user_type END,"
                        + "password_hash,password_salt,totp_secret,last_totp_step,enabled,totp_confirmed,"
                        + "CASE WHEN password_must_change IS NULL THEN 0 ELSE password_must_change END,created_at "
                        + "FROM users");
                statement.execute("DROP TABLE users");
                statement.execute("ALTER TABLE users_new RENAME TO users");
                statement.execute("COMMIT");
            } catch (SQLException e) {
                statement.execute("ROLLBACK");
                throw e;
            } finally {
                statement.execute("PRAGMA foreign_keys = ON");
            }
        }
    }

    private void migratePlainTotpSecrets(Connection connection) throws SQLException {
        java.util.Map<Long, String> pending = new java.util.LinkedHashMap<>();
        try (Statement select = connection.createStatement();
                ResultSet rows = select.executeQuery(
                        "SELECT id,totp_secret FROM users WHERE totp_secret <> '' AND totp_secret NOT LIKE 'v1:%'")) {
            while (rows.next()) {
                pending.put(rows.getLong(1), rows.getString(2));
            }
        }
        try (PreparedStatement update = connection.prepareStatement(
                "UPDATE users SET totp_secret = ? WHERE id = ?")) {
            for (java.util.Map.Entry<Long, String> row : pending.entrySet()) {
                update.setString(1, cipher.encrypt(row.getValue()));
                update.setLong(2, row.getKey());
                update.executeUpdate();
            }
        }
    }

    public record UserRow(long id, String username, String email, String userType, boolean enabled,
            boolean totpConfirmed) {
    }

    public java.util.List<UserRow> listUsers() throws SQLException {
        java.util.List<UserRow> users = new java.util.ArrayList<>();
        try (Connection connection = connect(); Statement statement = connection.createStatement();
                ResultSet rows = statement.executeQuery(
                        "SELECT id,username,email,user_type,enabled,totp_confirmed FROM users ORDER BY username")) {
            while (rows.next()) {
                users.add(new UserRow(rows.getLong(1), rows.getString(2), rows.getString(3), rows.getString(4),
                        rows.getInt(5) == 1, rows.getInt(6) == 1));
            }
        }
        return users;
    }

    public java.util.Optional<UserRow> findUser(long id) throws SQLException {
        return listUsers().stream().filter(user -> user.id() == id).findFirst();
    }

    public int setEnabled(long id, boolean enabled) throws SQLException {
        try (Connection connection = connect();
                PreparedStatement update = connection.prepareStatement("UPDATE users SET enabled = ? WHERE id = ?")) {
            update.setInt(1, enabled ? 1 : 0);
            update.setLong(2, id);
            return update.executeUpdate();
        }
    }
    public void audit(String event, String username, String ip, String detail) throws SQLException {
        String sql = "INSERT INTO audit_log(occurred_at,event,username,ip,detail) VALUES (?,?,?,?,?)";
        try (Connection connection = connect(); PreparedStatement insert = connection.prepareStatement(sql)) {
            insert.setString(1, java.time.Instant.now().toString());
            insert.setString(2, event);
            insert.setString(3, truncate(username, 254));
            insert.setString(4, truncate(ip, 64));
            insert.setString(5, truncate(detail, 500));
            insert.executeUpdate();
        }
    }

    public record AuditEntry(long id, String occurredAt, String event, String username, String ip, String detail) {
    }

    public java.util.List<AuditEntry> recentAudit(int limit) throws SQLException {
        String sql = "SELECT id,occurred_at,event,username,ip,detail FROM audit_log ORDER BY id DESC LIMIT ?";
        java.util.List<AuditEntry> entries = new java.util.ArrayList<>();
        try (Connection connection = connect(); PreparedStatement query = connection.prepareStatement(sql)) {
            query.setInt(1, Math.min(Math.max(limit, 1), 500));
            try (ResultSet rows = query.executeQuery()) {
                while (rows.next()) {
                    entries.add(new AuditEntry(rows.getLong(1), rows.getString(2), rows.getString(3),
                            rows.getString(4), rows.getString(5), rows.getString(6)));
                }
            }
        }
        return entries;
    }

    private static String truncate(String value, int max) {
        if (value == null) {
            return "";
        }
        return value.length() <= max ? value : value.substring(0, max);
    }

    public String createUser(String username, String email, String role, char[] password) throws SQLException {
        String totpSecret = Totp.generateSecret();
        byte[] salt = null;
        byte[] hash = null;
        try {
            validateUser(username, email, role, password);
            salt = new byte[SALT_BYTES];
            RANDOM.nextBytes(salt);
            hash = hashPassword(password, salt);

            String sql = "INSERT INTO users "
                    + "(username,email,user_type,password_hash,password_salt,totp_secret,totp_confirmed,password_must_change) "
                    + "VALUES (?,?,?,?,?,?,0,1)";
            try (Connection connection = connect(); PreparedStatement insert = connection.prepareStatement(sql)) {
                insert.setString(1, username.trim());
                insert.setString(2, email.trim().toLowerCase(Locale.ROOT));
                insert.setString(3, role);
                insert.setBytes(4, hash);
                insert.setBytes(5, salt);
                insert.setString(6, cipher.encrypt(totpSecret));
                insert.executeUpdate();
            }
            audit("USER_CREATED", username.trim(), "consola", "tipo=" + role);
            return totpSecret;
        } finally {
            Arrays.fill(password, '\0');
            if (hash != null) {
                Arrays.fill(hash, (byte) 0);
            }
            if (salt != null) {
                Arrays.fill(salt, (byte) 0);
            }
        }
    }

    public record PendingUser(long id, String username, String userType, boolean passwordMustChange)
            implements java.io.Serializable {
    }

    public record PasswordCheck(Result result, PendingUser user) {
    }

    public PasswordCheck verifyPassword(String identifier, char[] password) throws SQLException {
        String normalizedIdentifier = normalizeIdentifier(identifier);
        String identifierHash = sha256Hex(normalizedIdentifier);
        long now = System.currentTimeMillis();
        try (Connection connection = connect()) {
            connection.setAutoCommit(false);
            try {
                if (isLocked(connection, identifierHash, now)) {
                    connection.commit();
                    return new PasswordCheck(Result.LOCKED, null);
                }

                String sql = "SELECT id,username,user_type,password_hash,password_salt,enabled,password_must_change "
                        + "FROM users WHERE username = ? COLLATE NOCASE OR email = ? COLLATE NOCASE";
                byte[] storedHash = null;
                byte[] salt = null;
                boolean enabled = false;
                PendingUser user = null;
                try (PreparedStatement query = connection.prepareStatement(sql)) {
                    query.setString(1, identifier.trim());
                    query.setString(2, identifier.trim());
                    try (ResultSet result = query.executeQuery()) {
                        if (result.next()) {
                            user = new PendingUser(result.getLong("id"), result.getString("username"),
                                    result.getString("user_type"), result.getInt("password_must_change") == 1);
                            storedHash = result.getBytes("password_hash");
                            salt = result.getBytes("password_salt");
                            enabled = result.getInt("enabled") == 1;
                        }
                    }
                }

                byte[] comparisonHash = hashPassword(password, salt == null ? new byte[SALT_BYTES] : salt);
                boolean passwordValid = storedHash != null && MessageDigest.isEqual(storedHash, comparisonHash);
                Arrays.fill(comparisonHash, (byte) 0);
                if (storedHash != null) {
                    Arrays.fill(storedHash, (byte) 0);
                }
                if (salt != null) {
                    Arrays.fill(salt, (byte) 0);
                }

                if (enabled && passwordValid) {
                    clearAttempts(connection, identifierHash);
                    connection.commit();
                    return new PasswordCheck(Result.SUCCESS, user);
                }

                recordFailure(connection, identifierHash, now);
                connection.commit();
                return new PasswordCheck(isLocked(connection, identifierHash, now) ? Result.LOCKED : Result.INVALID,
                        null);
            } catch (Exception exception) {
                connection.rollback();
                if (exception instanceof SQLException) {
                    throw (SQLException) exception;
                }
                throw new SQLException("No se pudo verificar el acceso", exception);
            } finally {
                connection.setAutoCommit(true);
                Arrays.fill(password, '\0');
            }
        }
    }

    public Result verifySecondFactor(long userId, String authenticatorCode) throws SQLException {
        String attemptsKey = sha256Hex("2fa:" + userId);
        long now = System.currentTimeMillis();
        try (Connection connection = connect()) {
            connection.setAutoCommit(false);
            try {
                if (isLocked(connection, attemptsKey, now)) {
                    connection.commit();
                    return Result.LOCKED;
                }

                String totpSecret = null;
                long lastTotpStep = -1;
                boolean enabled = false;
                try (PreparedStatement query = connection.prepareStatement(
                        "SELECT totp_secret,last_totp_step,enabled FROM users WHERE id = ?")) {
                    query.setLong(1, userId);
                    try (ResultSet result = query.executeQuery()) {
                        if (result.next()) {
                            totpSecret = result.getString("totp_secret");
                            lastTotpStep = result.getLong("last_totp_step");
                            enabled = result.getInt("enabled") == 1;
                        }
                    }
                }

                boolean valid = false;
                if (enabled && totpSecret != null) {
                    long matchedStep = Totp.verify(cipher.decrypt(totpSecret), authenticatorCode,
                            now + totpClockOffsetMillis, lastTotpStep);
                    valid = matchedStep >= 0 && markTotpStepUsed(connection, userId, matchedStep);
                }

                if (valid) {
                    try (PreparedStatement confirm = connection.prepareStatement(
                            "UPDATE users SET totp_confirmed = 1 WHERE id = ?")) {
                        confirm.setLong(1, userId);
                        confirm.executeUpdate();
                    }
                    clearAttempts(connection, attemptsKey);
                    connection.commit();
                    return Result.SUCCESS;
                }

                recordFailure(connection, attemptsKey, now);
                connection.commit();
                return isLocked(connection, attemptsKey, now) ? Result.LOCKED : Result.INVALID;
            } catch (Exception exception) {
                connection.rollback();
                if (exception instanceof SQLException) {
                    throw (SQLException) exception;
                }
                throw new SQLException("No se pudo verificar el código", exception);
            } finally {
                connection.setAutoCommit(true);
            }
        }
    }

    public String enrollmentSecret(long userId) throws SQLException {
        try (Connection connection = connect(); PreparedStatement query = connection.prepareStatement(
                "SELECT totp_secret FROM users WHERE id = ? AND totp_confirmed = 0 AND enabled = 1")) {
            query.setLong(1, userId);
            try (ResultSet result = query.executeQuery()) {
                return result.next() ? cipher.decrypt(result.getString(1)) : null;
            }
        }
    }

    private static void clearAttempts(Connection connection, String key) throws SQLException {
        try (PreparedStatement delete = connection.prepareStatement(
                "DELETE FROM login_attempts WHERE identifier_hash = ?")) {
            delete.setString(1, key);
            delete.executeUpdate();
        }
    }

    private static boolean markTotpStepUsed(Connection connection, long userId, long step) throws SQLException {
        try (PreparedStatement update = connection.prepareStatement(
                "UPDATE users SET last_totp_step = ? WHERE id = ? AND last_totp_step < ?")) {
            update.setLong(1, step);
            update.setLong(2, userId);
            update.setLong(3, step);
            return update.executeUpdate() == 1;
        }
    }

    public String resetTotp(String identifier) throws SQLException {
        String secret = Totp.generateSecret();
        String sql = "UPDATE users SET totp_secret = ?, last_totp_step = -1, totp_confirmed = 0 "
                + "WHERE username = ? COLLATE NOCASE OR email = ? COLLATE NOCASE";
        try (Connection connection = connect()) {
            boolean changed;
            try (PreparedStatement update = connection.prepareStatement(sql)) {
                update.setString(1, cipher.encrypt(secret));
                update.setString(2, identifier.trim());
                update.setString(3, identifier.trim());
                changed = update.executeUpdate() == 1;
            }

            if (changed) {
                try (PreparedStatement find = connection.prepareStatement(
                        "SELECT id FROM users WHERE username = ? COLLATE NOCASE OR email = ? COLLATE NOCASE")) {
                    find.setString(1, identifier.trim());
                    find.setString(2, identifier.trim());
                    try (ResultSet result = find.executeQuery()) {
                        if (result.next()) {
                            clearAttempts(connection, sha256Hex("2fa:" + result.getLong(1)));
                        }
                    }
                }
            }
            audit(changed ? "TOTP_RESET" : "TOTP_RESET_NOT_FOUND", identifier.trim(), "consola", "");
            return changed ? secret : null;
        }
    }

    public void resetPassword(long id, char[] password) throws SQLException {
        byte[] salt = new byte[SALT_BYTES];
        byte[] hash = null;
        try {
            validatePassword(password);
            RANDOM.nextBytes(salt);
            hash = hashPassword(password, salt);
            try (Connection connection = connect();
                    PreparedStatement update = connection.prepareStatement(
                            "UPDATE users SET password_hash=?,password_salt=?,password_must_change=1 WHERE id=?")) {
                update.setBytes(1, hash);
                update.setBytes(2, salt);
                update.setLong(3, id);
                if (update.executeUpdate() != 1) {
                    throw new SQLException("La cuenta no existe.");
                }
            }
            clearLoginAttempts(id);
        } finally {
            Arrays.fill(password, '\0');
            if (hash != null) {
                Arrays.fill(hash, (byte) 0);
            }
            Arrays.fill(salt, (byte) 0);
        }
    }

    public void changePassword(long id, char[] password) throws SQLException {
        byte[] salt = new byte[SALT_BYTES];
        byte[] hash = null;
        try {
            validatePassword(password);
            RANDOM.nextBytes(salt);
            hash = hashPassword(password, salt);
            try (Connection connection = connect();
                    PreparedStatement update = connection.prepareStatement(
                            "UPDATE users SET password_hash=?,password_salt=?,password_must_change=0 WHERE id=?")) {
                update.setBytes(1, hash);
                update.setBytes(2, salt);
                update.setLong(3, id);
                if (update.executeUpdate() != 1) {
                    throw new SQLException("La cuenta no existe.");
                }
            }
            clearLoginAttempts(id);
        } finally {
            Arrays.fill(password, '\0');
            if (hash != null) {
                Arrays.fill(hash, (byte) 0);
            }
            Arrays.fill(salt, (byte) 0);
        }
    }

    private void clearLoginAttempts(long id) throws SQLException {
        try (Connection connection = connect();
                PreparedStatement query = connection.prepareStatement(
                        "SELECT username,email FROM users WHERE id=?")) {
            query.setLong(1, id);
            try (ResultSet result = query.executeQuery()) {
                if (result.next()) {
                    clearAttempts(connection, sha256Hex(normalizeIdentifier(result.getString("username"))));
                    clearAttempts(connection, sha256Hex(normalizeIdentifier(result.getString("email"))));
                }
            }
        }
    }

    public static boolean isValidPassword(char[] password) {
        if (password == null || password.length < 8 || password.length > 16) {
            return false;
        }
        boolean uppercase = false;
        boolean digit = false;
        boolean special = false;
        for (char character : password) {
            uppercase |= Character.isUpperCase(character);
            digit |= Character.isDigit(character);
            special |= !Character.isLetterOrDigit(character);
        }
        return uppercase && digit && special;
    }

    private static void validateUser(String username, String email, String role, char[] password) {
        if (username == null || !username.trim().matches("[A-Za-z0-9._-]{3,32}")) {
            throw new IllegalArgumentException("El usuario debe tener de 3 a 32 caracteres válidos.");
        }
        if (email == null || email.length() > 254
                || !email.matches("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")) {
            throw new IllegalArgumentException("El correo no tiene un formato válido.");
        }
        if (!Roles.isValid(role)) {
            throw new IllegalArgumentException("Tipo de usuario no válido.");
        }
        validatePassword(password);
    }

    private static void validatePassword(char[] password) {
        if (!isValidPassword(password)) {
            throw new IllegalArgumentException(
                    "La contraseña debe tener entre 8 y 16 caracteres, mayúscula, número y carácter especial.");
        }
    }

    private static byte[] hashPassword(char[] password, byte[] salt) throws SQLException {
        PBEKeySpec spec = new PBEKeySpec(password, salt, PASSWORD_ITERATIONS, HASH_BITS);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
        } catch (Exception exception) {
            throw new SQLException("No se pudo calcular el hash de contraseña", exception);
        } finally {
            spec.clearPassword();
        }
    }

    private static boolean isLocked(Connection connection, String identifierHash, long now) throws SQLException {
        try (PreparedStatement query = connection.prepareStatement(
                "SELECT locked_until FROM login_attempts WHERE identifier_hash = ?")) {
            query.setString(1, identifierHash);
            try (ResultSet result = query.executeQuery()) {
                return result.next() && result.getLong(1) > now;
            }
        }
    }

    private static void recordFailure(Connection connection, String identifierHash, long now) throws SQLException {
        int attempts = 0;
        try (PreparedStatement query = connection.prepareStatement(
                "SELECT attempts FROM login_attempts WHERE identifier_hash = ?")) {
            query.setString(1, identifierHash);
            try (ResultSet result = query.executeQuery()) {
                if (result.next()) {
                    attempts = result.getInt(1);
                }
            }
        }
        attempts++;
        long lockedUntil = attempts >= MAX_ATTEMPTS ? now + LOCK_MILLIS : 0;
        try (PreparedStatement upsert = connection.prepareStatement(
                "INSERT INTO login_attempts(identifier_hash,attempts,locked_until) VALUES(?,?,?) "
                        + "ON CONFLICT(identifier_hash) DO UPDATE SET attempts=excluded.attempts,"
                        + "locked_until=excluded.locked_until")) {
            upsert.setString(1, identifierHash);
            upsert.setInt(2, attempts);
            upsert.setLong(3, lockedUntil);
            upsert.executeUpdate();
        }
    }

    private static String normalizeIdentifier(String identifier) {
        if (identifier == null) {
            return "";
        }
        return Normalizer.normalize(identifier.trim(), Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
    }

    private static String sha256Hex(String value) throws SQLException {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder output = new StringBuilder(digest.length * 2);
            for (byte item : digest) {
                output.append(String.format(Locale.ROOT, "%02x", item & 0xff));
            }
            return output.toString();
        } catch (Exception exception) {
            throw new SQLException("No se pudo procesar el identificador", exception);
        }
    }

}
