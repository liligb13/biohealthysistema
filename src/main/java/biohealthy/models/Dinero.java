package biohealthy.models;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;

public final class Dinero {
    private Dinero() {
    }

    public static String texto(long centavos) {
        return String.format(Locale.US, "%s$%,.2f", centavos < 0 ? "-" : "", Math.abs(centavos) / 100.0);
    }

    public static long parse(String texto) {
        if (texto == null) {
            throw new IllegalArgumentException("Escribe una cantidad.");
        }
        String limpio = texto.replace("$", "").replace(",", "").replace(" ", "");
        try {
            BigDecimal valor = new BigDecimal(limpio);
            if (valor.signum() < 0 || valor.compareTo(new BigDecimal("1000000")) > 0) {
                throw new IllegalArgumentException("La cantidad no es válida.");
            }
            return valor.setScale(2, RoundingMode.HALF_UP).movePointRight(2).longValueExact();
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("\"" + texto + "\" no es una cantidad válida.");
        }
    }

    public static String entrada(long centavos) {
        return String.format(Locale.US, "%.2f", centavos / 100.0);
    }
}
