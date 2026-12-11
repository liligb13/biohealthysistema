PRAGMA foreign_keys = ON;

CREATE TABLE IF NOT EXISTS users (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    username TEXT NOT NULL COLLATE NOCASE UNIQUE,
    email TEXT NOT NULL COLLATE NOCASE UNIQUE,
    user_type TEXT NOT NULL CHECK (user_type IN ('ADMIN', 'RESPONSABLE', 'MEDICO', 'ENFERMERA')),
    password_hash BLOB NOT NULL,
    password_salt BLOB NOT NULL,
    totp_secret TEXT NOT NULL,
    last_totp_step INTEGER NOT NULL DEFAULT -1 CHECK (last_totp_step >= -1),
    enabled INTEGER NOT NULL DEFAULT 1 CHECK (enabled IN (0, 1)),
    totp_confirmed INTEGER NOT NULL DEFAULT 1 CHECK (totp_confirmed IN (0, 1)),
    password_must_change INTEGER NOT NULL DEFAULT 0 CHECK (password_must_change IN (0, 1)),
    created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS login_attempts (
    identifier_hash TEXT PRIMARY KEY,
    attempts INTEGER NOT NULL DEFAULT 0 CHECK (attempts >= 0),
    locked_until INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS hojas_enfermeria (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    paciente_id INTEGER NOT NULL REFERENCES pacientes(id),
    fecha_hora TEXT NOT NULL,
    peso REAL,
    temperatura REAL,
    frecuencia_cardiaca INTEGER,
    saturacion_oxigeno INTEGER,
    glucosa REAL,
    presion_arterial TEXT NOT NOT NULL DEFAULT '',
    tratamiento TEXT NOT NULL DEFAULT '',
    observaciones TEXT NOT NULL DEFAULT '',
    usuario TEXT NOT NULL,
    creado TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
);
