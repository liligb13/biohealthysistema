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
        assertTrue(Roles.permissionsOf("RECEPCION").contains(Permission.GESTIONAR_CITAS));
        assertFalse(Roles.permissionsOf("RECEPCION").contains(Permission.VER_EXPEDIENTE_CLINICO));
    }

    @Test
    void doctorReadsClinicalDataButNotAudit() {
        assertTrue(Roles.permissionsOf("MEDICO").contains(Permission.VER_EXPEDIENTE_CLINICO));
        assertFalse(Roles.permissionsOf("MEDICO").contains(Permission.VER_AUDITORIA));
    }

    @Test
    void unknownRoleHasNoPermissions() {
        assertTrue(Roles.permissionsOf("OTRO").isEmpty());
        assertTrue(Roles.permissionsOf(null).isEmpty());
    }
}
