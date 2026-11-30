package biohealthy.models;

import java.util.EnumSet;
import java.util.Set;

public final class Roles {
    private Roles() {
    }

    public static Set<Permission> permissionsOf(String userType) {
        if (userType == null) {
            return EnumSet.noneOf(Permission.class);
        }
        return switch (userType) {
            case "ADMIN" -> EnumSet.of(Permission.VER_AUDITORIA, Permission.ADMINISTRAR_USUARIOS);
            case "MEDICO" -> EnumSet.of(Permission.VER_EXPEDIENTE_CLINICO);
            case "RECEPCION" -> EnumSet.of(Permission.GESTIONAR_CITAS);
            default -> EnumSet.noneOf(Permission.class);
        };
    }
}
