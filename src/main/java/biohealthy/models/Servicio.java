package biohealthy.models;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;

public record Servicio(long id, String nombre, long precioCentavos, String comisionTipo, long comisionValor,
                       String formatoEnfermeria, boolean activo) {
    public static final String SIN_FORMATO = "SIN_FORMATO";
    public static final String SIGNOS_VITALES = "SIGNOS_VITALES";
    public static final String OZONO_MENOR = "OZONO_MENOR";
    public static final String OZONO_MAYOR = "OZONO_MAYOR";
    public static final String HOJA_ENFERMERIA = "HOJA_ENFERMERIA";

    public Servicio(long id, String nombre, long precioCentavos, String comisionTipo, long comisionValor,
            boolean activo) {
        this(id, nombre, precioCentavos, comisionTipo, comisionValor, SIN_FORMATO, activo);
    }

    public String precio() {
        return Dinero.texto(precioCentavos);
    }

    public String precioEntrada() {
        return Dinero.entrada(precioCentavos);
    }

    public long comision(long cobradoCentavos) {
        return switch (comisionTipo) {
            case "FIJA" -> comisionValor;
            case "PORCENTAJE" -> BigDecimal.valueOf(cobradoCentavos).multiply(BigDecimal.valueOf(comisionValor))
                    .divide(BigDecimal.valueOf(10000), 0, RoundingMode.HALF_UP).longValue();
            default -> 0;
        };
    }

    public String comisionTexto() {
        return switch (comisionTipo) {
            case "FIJA" -> Dinero.texto(comisionValor) + " fijos al médico";
            case "PORCENTAJE" -> String.format(Locale.US, "%s%% al médico", trim(comisionValor / 100.0));
            default -> "Sin comisión";
        };
    }

    public String comisionEntrada() {
        return switch (comisionTipo) {
            case "FIJA" -> Dinero.entrada(comisionValor);
            case "PORCENTAJE" -> trim(comisionValor / 100.0);
            default -> "";
        };
    }

    private static String trim(double v) {
        return v == Math.floor(v) ? String.valueOf((long) v) : String.format(Locale.US, "%.2f", v);
    }
}
