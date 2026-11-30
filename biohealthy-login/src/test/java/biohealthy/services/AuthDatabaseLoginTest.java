package biohealthy.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import biohealthy.services.AuthDatabase.PasswordCheck;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AuthDatabaseLoginTest {
    private static final char[] PASSWORD = "ValidPass1!".toCharArray();

    @TempDir
    Path tempDirectory;

    private AuthDatabase newDatabase() throws Exception {
        return newDatabase(0L);
    }

    private AuthDatabase newDatabase(long totpClockOffsetMillis) throws Exception {
        System.setProperty("user.dir", tempDirectory.toString());
        System.setProperty("biohealthy.totp.key", java.util.Base64.getEncoder().encodeToString(new byte[32]));
        return new AuthDatabase(totpClockOffsetMillis);
    }

    private static char[] password() {
        return PASSWORD.clone();
    }

    private static String currentCode(String secret) {
        return Totp.code(secret, System.currentTimeMillis() / Totp.STEP_MILLIS);
    }

    @Test
    void twoStepLoginWorksAndCodeCannotBeReused() throws Exception {
        String original = System.getProperty("user.dir");
        try {
            AuthDatabase database = newDatabase();
            String secret = database.createUser("login-user", "login@example.test", "ADMIN", password());

            PasswordCheck step1 = database.verifyPassword("login-user", password());
            assertEquals(AuthDatabase.Result.SUCCESS, step1.result());
            assertEquals("ADMIN", step1.user().userType());

            String code = currentCode(secret);
            assertEquals(AuthDatabase.Result.SUCCESS, database.verifySecondFactor(step1.user().id(), code));
            assertEquals(AuthDatabase.Result.INVALID, database.verifySecondFactor(step1.user().id(), code));
        } finally {
            restore(original);
        }
    }

    @Test
    void secondFactorUsesConfiguredClockOffset() throws Exception {
        String original = System.getProperty("user.dir");
        long offsetMillis = 60 * 60 * 1000L;
        try {
            AuthDatabase database = newDatabase(offsetMillis);
            String secret = database.createUser("login-user", "login@example.test", "ADMIN", password());
            long id = database.verifyPassword("login-user", password()).user().id();
            String code = Totp.code(secret, (System.currentTimeMillis() + offsetMillis) / Totp.STEP_MILLIS);

            assertEquals(AuthDatabase.Result.SUCCESS, database.verifySecondFactor(id, code));
        } finally {
            restore(original);
        }
    }

    @Test
    void loginByEmailWorksToo() throws Exception {
        String original = System.getProperty("user.dir");
        try {
            AuthDatabase database = newDatabase();
            database.createUser("login-user", "login@example.test", "MEDICO", password());
            assertEquals(AuthDatabase.Result.SUCCESS,
                    database.verifyPassword("LOGIN@example.test", password()).result());
        } finally {
            restore(original);
        }
    }

    @Test
    void wrongPasswordIsRejectedAndGivesNoUser() throws Exception {
        String original = System.getProperty("user.dir");
        try {
            AuthDatabase database = newDatabase();
            database.createUser("login-user", "login@example.test", "ADMIN", password());
            PasswordCheck check = database.verifyPassword("login-user", "WrongPass1!".toCharArray());
            assertEquals(AuthDatabase.Result.INVALID, check.result());
            assertNull(check.user());
            assertEquals(AuthDatabase.Result.INVALID,
                    database.verifyPassword("no-existe", password()).result());
        } finally {
            restore(original);
        }
    }

    @Test
    void rejectsWrongAuthenticatorCodeAndLocksAfterFiveFailures() throws Exception {
        String original = System.getProperty("user.dir");
        try {
            AuthDatabase database = newDatabase();
            String secret = database.createUser("login-user", "login@example.test", "ADMIN", password());
            long id = database.verifyPassword("login-user", password()).user().id();

            for (int i = 0; i < 4; i++) {
                assertEquals(AuthDatabase.Result.INVALID, database.verifySecondFactor(id, "000000"));
            }
            assertEquals(AuthDatabase.Result.LOCKED, database.verifySecondFactor(id, "000000"));
            assertEquals(AuthDatabase.Result.LOCKED, database.verifySecondFactor(id, currentCode(secret)));
        } finally {
            restore(original);
        }
    }

    @Test
    void newAccountShowsEnrollmentSecretUntilFirstCodeIsConfirmed() throws Exception {
        String original = System.getProperty("user.dir");
        try {
            AuthDatabase database = newDatabase();
            String secret = database.createUser("login-user", "login@example.test", "RECEPCION", password());
            long id = database.verifyPassword("login-user", password()).user().id();

            assertEquals(secret, database.enrollmentSecret(id));
            assertEquals(AuthDatabase.Result.INVALID, database.verifySecondFactor(id, "000000"));
            assertNotNull(database.enrollmentSecret(id));
            assertEquals(AuthDatabase.Result.SUCCESS, database.verifySecondFactor(id, currentCode(secret)));
            assertNull(database.enrollmentSecret(id));
        } finally {
            restore(original);
        }
    }

    @Test
    void resetTotpShowsQrAgainWithNewSecret() throws Exception {
        String original = System.getProperty("user.dir");
        try {
            AuthDatabase database = newDatabase();
            String oldSecret = database.createUser("login-user", "login@example.test", "ADMIN", password());
            long id = database.verifyPassword("login-user", password()).user().id();
            database.verifySecondFactor(id, currentCode(oldSecret));
            assertNull(database.enrollmentSecret(id));

            String newSecret = database.resetTotp("login-user");
            assertNotNull(newSecret);
            assertEquals(newSecret, database.enrollmentSecret(id));
        } finally {
            restore(original);
        }
    }

    @Test
    void resetTotpClearsAnActiveLockout() throws Exception {
        String original = System.getProperty("user.dir");
        try {
            AuthDatabase database = newDatabase();
            database.createUser("login-user", "login@example.test", "ADMIN", password());
            long id = database.verifyPassword("login-user", password()).user().id();
            for (int i = 0; i < 5; i++) {
                database.verifySecondFactor(id, "000000");
            }
            assertEquals(AuthDatabase.Result.LOCKED, database.verifySecondFactor(id, "000000"));

            String newSecret = database.resetTotp("login-user");
            assertEquals(AuthDatabase.Result.SUCCESS, database.verifySecondFactor(id, currentCode(newSecret)));
        } finally {
            restore(original);
        }
    }

    @Test
    void oldDatabaseWithoutConfirmationColumnKeepsAccountsConfirmed() throws Exception {
        String original = System.getProperty("user.dir");
        try {
            System.setProperty("user.dir", tempDirectory.toString());
            System.setProperty("biohealthy.totp.key", java.util.Base64.getEncoder().encodeToString(new byte[32]));
            Path dataDir = tempDirectory.resolve("data");
            java.nio.file.Files.createDirectories(dataDir);
            try (java.sql.Connection c = java.sql.DriverManager.getConnection(
                    "jdbc:sqlite:" + dataDir.resolve("biohealthy.db").toAbsolutePath());
                    java.sql.Statement s = c.createStatement()) {
                s.execute("CREATE TABLE users (id INTEGER PRIMARY KEY AUTOINCREMENT,"
                        + "username TEXT NOT NULL COLLATE NOCASE UNIQUE,email TEXT NOT NULL COLLATE NOCASE UNIQUE,"
                        + "user_type TEXT NOT NULL,password_hash BLOB NOT NULL,password_salt BLOB NOT NULL,"
                        + "totp_secret TEXT NOT NULL,last_totp_step INTEGER NOT NULL DEFAULT -1,"
                        + "enabled INTEGER NOT NULL DEFAULT 1,created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP)");
                s.execute("INSERT INTO users(username,email,user_type,password_hash,password_salt,totp_secret) "
                        + "VALUES('vieja','vieja@example.test','ADMIN',x'00',x'00','JBSWY3DPEHPK3PXP')");
            }
            AuthDatabase database = new AuthDatabase();
            assertNull(database.enrollmentSecret(1));
        } finally {
            restore(original);
        }
    }

    @Test
    void qrIsSelfContainedSvg() {
        String svg = QrCodes.svg(Totp.otpauthUri("BioHealthy", "login-user", "JBSWY3DPEHPK3PXP"));
        org.junit.jupiter.api.Assertions.assertTrue(svg.startsWith("<svg"));
        org.junit.jupiter.api.Assertions.assertTrue(svg.contains("<path"));
        org.junit.jupiter.api.Assertions.assertFalse(svg.contains("<script"));
    }

    private static void restore(String originalUserDirectory) {
        if (originalUserDirectory == null) {
            System.clearProperty("user.dir");
        } else {
            System.setProperty("user.dir", originalUserDirectory);
        }
    }
}
