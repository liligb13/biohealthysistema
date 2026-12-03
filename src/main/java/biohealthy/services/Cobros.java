package biohealthy.services;

import biohealthy.models.Servicio;
import java.util.List;

public final class Cobros {
    private Cobros() {
    }

    public record Item(Servicio servicio, boolean cortesia) {
        public long cobrado() {
            return cortesia ? 0 : servicio.precioCentavos();
        }

        public long comision() {
            return servicio.comision(cobrado());
        }
    }

    public record Calculo(long total, long efectivo, long tarjeta, long comision) {
    }

    public static Calculo calcular(List<Item> items, String metodo, long efectivoCentavos) {
        if (items == null || items.isEmpty()) {
            throw new IllegalArgumentException("Elige al menos un tratamiento o servicio.");
        }
        long total = items.stream().mapToLong(Item::cobrado).sum();
        long comision = items.stream().mapToLong(Item::comision).sum();
        if (total == 0) {
            return new Calculo(0, 0, 0, comision); // todo cortesía: no hay forma de pago
        }
        return switch (metodo == null ? "" : metodo) {
            case "EFECTIVO" -> new Calculo(total, total, 0, comision);
            case "TARJETA" -> new Calculo(total, 0, total, comision);
            case "COMBINADO" -> {
                if (efectivoCentavos <= 0 || efectivoCentavos >= total) {
                    throw new IllegalArgumentException(
                            "En pago combinado, el efectivo debe ser mayor a $0 y menor al total.");
                }
                yield new Calculo(total, efectivoCentavos, total - efectivoCentavos, comision);
            }
            default -> throw new IllegalArgumentException("Elige cómo pagó: efectivo, tarjeta o combinado.");
        };
    }
}
