package biohealthy.models;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class RolesTest {
    @Test
    void adminDoesNotReadClinicalData() {
        assertTrue(Roles.permissionsOf("ADMIN").contains(Permission.VER_AUDITORIA));
        assertFalse(Roles.permissionsOf("ADMIN").contains(Permission.VER_EXPEDIENTE_CLINICO));
    }

    @Test
    void receptionNeverSeesClinicalData() {
        assertTrue(Roles.permissionsOf("RESPONSABLE").contains(Permission.GESTIONAR_CITAS));
        assertTrue(Roles.permissionsOf("RESPONSABLE").contains(Permission.VER_ENFERMERIA));
        assertFalse(Roles.permissionsOf("RESPONSABLE").contains(Permission.GESTIONAR_RECETAS));
        assertFalse(Roles.permissionsOf("RESPONSABLE").contains(Permission.ADMINISTRAR_USUARIOS));
        assertFalse(Roles.permissionsOf("RESPONSABLE").contains(Permission.REGISTRAR_ENFERMERIA));
        assertFalse(Roles.permissionsOf("RESPONSABLE").contains(Permission.VER_EXPEDIENTE_CLINICO));
    }

    @Test
    void responsableRunsTheClinicButDoesNotSeeAudit() {
        var p = Roles.permissionsOf("RESPONSABLE");
        assertTrue(p.contains(Permission.ADMINISTRAR_CLINICA));
        assertFalse(p.contains(Permission.ADMINISTRAR_USUARIOS));
        assertTrue(p.contains(Permission.GESTIONAR_INVENTARIO));
        assertFalse(p.contains(Permission.VER_AUDITORIA));
    }

    @Test
    void nurseRegistersNursingButCannotManageAppointments() {
        var p = Roles.permissionsOf("ENFERMERA");
        assertTrue(p.contains(Permission.REGISTRAR_ENFERMERIA));
        assertFalse(p.contains(Permission.ESCRIBIR_HISTORIA_CLINICA));
        assertTrue(p.contains(Permission.GESTIONAR_INVENTARIO));
        assertFalse(p.contains(Permission.GESTIONAR_CITAS));
        assertFalse(p.contains(Permission.VER_AUDITORIA));
    }

    @Test
    void doctorReadsClinicalDataButNotAudit() {
        assertTrue(Roles.permissionsOf("MEDICO").contains(Permission.VER_EXPEDIENTE_CLINICO));
        assertTrue(Roles.permissionsOf("MEDICO").contains(Permission.ESCRIBIR_HISTORIA_CLINICA));
        assertFalse(Roles.permissionsOf("MEDICO").contains(Permission.GESTIONAR_CITAS));
        assertFalse(Roles.permissionsOf("MEDICO").contains(Permission.VER_ENFERMERIA));
        assertFalse(Roles.permissionsOf("MEDICO").contains(Permission.VER_AUDITORIA));
    }

    @Test
    void unknownRoleHasNoPermissions() {
        assertTrue(Roles.permissionsOf("OTRO").isEmpty());
        assertTrue(Roles.permissionsOf(null).isEmpty());
    }

    @Test
    void supportsOnlyTheFiveConfiguredRoles() {
        assertTrue(Roles.isValid("ADMIN"));
        assertTrue(Roles.isValid("RESPONSABLE"));
        assertTrue(Roles.isValid("MEDICO"));
        assertTrue(Roles.isValid("ENFERMERA"));
        assertFalse(Roles.isValid("RECEPCION"));
        assertFalse(Roles.isValid("OTRO"));
    }
}
