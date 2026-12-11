package biohealthy.models;

import java.util.EnumSet;
import java.util.Set;

public final class Roles {
    private static final Set<String> SUPPORTED = Set.of("ADMIN", "RESPONSABLE", "MEDICO", "ENFERMERA");

    private Roles() {
    }

    public static boolean isValid(String role) {
        return role != null && SUPPORTED.contains(role);
    }

    public static Set<Permission> permissionsOf(String userType) {
        if (userType == null) {
            return EnumSet.noneOf(Permission.class);
        }
        return switch (userType) {
            case "ADMIN" -> EnumSet.of(Permission.VER_AUDITORIA, Permission.ADMINISTRAR_USUARIOS);
            case "RESPONSABLE" -> EnumSet.of(Permission.GESTIONAR_RECETAS, Permission.GESTIONAR_CITAS, Permission.ADMINISTRAR_CLINICA,
                    Permission.ADMINISTRAR_USUARIOS, Permission.VER_ENFERMERIA,
                    Permission.GESTIONAR_INVENTARIO);
            case "MEDICO" -> EnumSet.of(Permission.VER_EXPEDIENTE_CLINICO, Permission.GESTIONAR_RECETAS,
                    Permission.GESTIONAR_CITAS);
            case "ENFERMERA" -> EnumSet.of(Permission.VER_EXPEDIENTE_CLINICO, Permission.VER_ENFERMERIA,
                    Permission.REGISTRAR_ENFERMERIA,
                    Permission.GESTIONAR_INVENTARIO);
            default -> EnumSet.noneOf(Permission.class);
        };
    }
}
