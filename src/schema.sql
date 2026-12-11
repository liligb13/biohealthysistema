PRAGMA foreign_keys = ON;

CREATE TABLE IF NOT EXISTS users (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    username TEXT NOT NULL COLLATE NOCASE UNIQUE,
    email TEXT NOT NULL COLLATE NOCASE UNIQUE,
    user_type TEXT NOT NULL CHECK(user_type IN ('ADMIN','RESPONSABLE','MEDICO','ENFERMERA')),
    password_hash BLOB NOT NULL,
    password_salt BLOB NOT NULL,
    totp_secret TEXT NOT NULL,
    last_totp_step INTEGER NOT NULL DEFAULT -1 CHECK(last_totp_step >= -1),
    enabled INTEGER NOT NULL DEFAULT 1 CHECK(enabled IN (0,1)),
    totp_confirmed INTEGER NOT NULL DEFAULT 1 CHECK(totp_confirmed IN (0,1)),
    password_must_change INTEGER NOT NULL DEFAULT 0 CHECK(password_must_change IN (0,1)),
    created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS login_attempts (
    identifier_hash TEXT PRIMARY KEY,
    attempts INTEGER NOT NULL DEFAULT 0 CHECK(attempts >= 0),
    locked_until INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS audit_log (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    occurred_at TEXT NOT NULL,
    event TEXT NOT NULL,
    username TEXT NOT NULL,
    ip TEXT NOT NULL,
    detail TEXT NOT NULL DEFAULT ''
);

CREATE TABLE IF NOT EXISTS pacientes (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    nombre TEXT NOT NULL,
    direccion TEXT NOT NULL DEFAULT '',
    telefono TEXT NOT NULL,
    correo TEXT NOT NULL DEFAULT '',
    nacimiento TEXT,
    notas TEXT NOT NULL DEFAULT '',
    creado TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS medicos (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    nombre TEXT NOT NULL UNIQUE,
    cedula TEXT NOT NULL DEFAULT '',
    color TEXT NOT NULL,
    activo INTEGER NOT NULL DEFAULT 1
);

CREATE TABLE IF NOT EXISTS servicios (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    nombre TEXT NOT NULL UNIQUE,
    precio_centavos INTEGER NOT NULL CHECK(precio_centavos >= 0),
    comision_tipo TEXT NOT NULL DEFAULT 'NINGUNA'
        CHECK(comision_tipo IN ('NINGUNA','FIJA','PORCENTAJE')),
    comision_valor INTEGER NOT NULL DEFAULT 0 CHECK(comision_valor >= 0),
    formato_enfermeria TEXT NOT NULL DEFAULT 'SIN_FORMATO'
        CHECK(formato_enfermeria IN ('SIN_FORMATO','SIGNOS_VITALES','OZONO_MENOR',
            'OZONO_MAYOR','HOJA_ENFERMERIA')),
    activo INTEGER NOT NULL DEFAULT 1
);

CREATE TABLE IF NOT EXISTS citas (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    paciente_id INTEGER NOT NULL REFERENCES pacientes(id),
    medico_id INTEGER NOT NULL REFERENCES medicos(id),
    servicio_id INTEGER NOT NULL REFERENCES servicios(id),
    fecha_hora TEXT NOT NULL,
    estado TEXT NOT NULL DEFAULT 'PENDIENTE'
        CHECK(estado IN ('PENDIENTE','CONFIRMADA','CANCELADA')),
    flujo_estado TEXT NOT NULL DEFAULT 'PENDIENTE'
        CHECK(flujo_estado IN ('PENDIENTE','CONFIRMADA','POR_PREPARAR',
            'PREPARADO','POR_COBRAR','COBRADA','CANCELADA')),
    notas TEXT NOT NULL DEFAULT '',
    creada TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE UNIQUE INDEX IF NOT EXISTS ux_citas_medico_hora
    ON citas(medico_id,fecha_hora) WHERE estado <> 'CANCELADA';
CREATE INDEX IF NOT EXISTS ix_citas_fecha ON citas(fecha_hora);
CREATE INDEX IF NOT EXISTS ix_pacientes_nombre ON pacientes(nombre COLLATE NOCASE);

CREATE TABLE IF NOT EXISTS notas_clinicas (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    paciente_id INTEGER NOT NULL REFERENCES pacientes(id),
    tipo TEXT NOT NULL CHECK(tipo IN ('HISTORIA_CLINICA','NOTA_EVOLUCION')),
    fecha_hora TEXT NOT NULL,
    datos_json TEXT NOT NULL,
    usuario TEXT NOT NULL
);
CREATE INDEX IF NOT EXISTS ix_notas_clinicas_paciente
    ON notas_clinicas(paciente_id,fecha_hora DESC);

CREATE TABLE IF NOT EXISTS hojas_enfermeria (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    paciente_id INTEGER NOT NULL REFERENCES pacientes(id),
    fecha_hora TEXT NOT NULL,
    peso REAL,
    temperatura REAL,
    frecuencia_cardiaca INTEGER,
    saturacion_oxigeno INTEGER,
    glucosa REAL,
    presion_arterial TEXT NOT NULL DEFAULT '',
    tratamiento TEXT NOT NULL DEFAULT '',
    observaciones TEXT NOT NULL DEFAULT '',
    tipo TEXT NOT NULL DEFAULT 'HOJA_ENFERMERIA',
    datos_json TEXT NOT NULL DEFAULT '{}',
    usuario TEXT NOT NULL,
    creado TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS ix_hojas_enfermeria_paciente
    ON hojas_enfermeria(paciente_id,fecha_hora DESC);

CREATE TABLE IF NOT EXISTS stock_items (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    nombre TEXT NOT NULL COLLATE NOCASE UNIQUE,
    existencia INTEGER NOT NULL DEFAULT 0 CHECK(existencia >= 0)
);

CREATE TABLE IF NOT EXISTS stock_movimientos (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    articulo_id INTEGER NOT NULL REFERENCES stock_items(id),
    fecha_hora TEXT NOT NULL,
    tipo TEXT NOT NULL CHECK(tipo IN ('ENTRADA','SALIDA','AJUSTE')),
    cantidad INTEGER NOT NULL CHECK(cantidad >= 0),
    variacion INTEGER NOT NULL,
    existencia INTEGER NOT NULL CHECK(existencia >= 0),
    referencia TEXT NOT NULL DEFAULT '',
    usuario TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS servicio_insumos (
    servicio_id INTEGER NOT NULL REFERENCES servicios(id) ON DELETE CASCADE,
    articulo_id INTEGER NOT NULL REFERENCES stock_items(id),
    cantidad INTEGER NOT NULL CHECK(cantidad > 0),
    PRIMARY KEY(servicio_id,articulo_id)
);

CREATE TABLE IF NOT EXISTS recetas (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    paciente_id INTEGER NOT NULL REFERENCES pacientes(id),
    medico_id INTEGER NOT NULL REFERENCES medicos(id),
    medico_nombre TEXT NOT NULL,
    cedula TEXT NOT NULL DEFAULT '',
    especialidad TEXT NOT NULL DEFAULT '',
    cedula_estatal TEXT NOT NULL DEFAULT '',
    fecha TEXT NOT NULL,
    nacimiento TEXT,
    sexo TEXT NOT NULL CHECK(sexo IN ('F','M','O')),
    alergia INTEGER NOT NULL CHECK(alergia IN (0,1)),
    alergias TEXT NOT NULL DEFAULT '',
    indicaciones TEXT NOT NULL,
    creado_por TEXT NOT NULL,
    creado_en TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS cobros (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    cita_id INTEGER UNIQUE REFERENCES citas(id),
    paciente_id INTEGER NOT NULL REFERENCES pacientes(id),
    medico_id INTEGER NOT NULL REFERENCES medicos(id),
    fecha_hora TEXT NOT NULL,
    total_centavos INTEGER NOT NULL CHECK(total_centavos >= 0),
    efectivo_centavos INTEGER NOT NULL CHECK(efectivo_centavos >= 0),
    tarjeta_centavos INTEGER NOT NULL CHECK(tarjeta_centavos >= 0),
    cobrado_por TEXT NOT NULL,
    CHECK(efectivo_centavos + tarjeta_centavos = total_centavos)
);

CREATE TABLE IF NOT EXISTS cobro_items (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    cobro_id INTEGER NOT NULL REFERENCES cobros(id),
    servicio_id INTEGER NOT NULL REFERENCES servicios(id),
    nombre TEXT NOT NULL,
    precio_centavos INTEGER NOT NULL CHECK(precio_centavos >= 0),
    precio_regular_centavos INTEGER NOT NULL DEFAULT 0 CHECK(precio_regular_centavos >= 0),
    cortesia INTEGER NOT NULL DEFAULT 0 CHECK(cortesia IN (0,1)),
    comision_centavos INTEGER NOT NULL CHECK(comision_centavos >= 0)
);

CREATE TABLE IF NOT EXISTS cierres_caja (
    dia TEXT PRIMARY KEY,
    cerrado_en TEXT NOT NULL,
    cerrado_por TEXT NOT NULL
);
