package biohealthy.models;

import java.time.LocalDateTime;

public record Cobro(long id, LocalDateTime fechaHora, long pacienteId, String pacienteNombre, long medicoId,
                    String medicoNombre, String medicoColor, long totalCentavos, long efectivoCentavos,
                    long tarjetaCentavos, long comisionCentavos, int cortesias, String servicios,
                    String cobradoPor) {
    public String total() { return Dinero.texto(totalCentavos); }
    public String efectivo() { return Dinero.texto(efectivoCentavos); }
    public String tarjeta() { return Dinero.texto(tarjetaCentavos); }
    public String comision() { return Dinero.texto(comisionCentavos); }
    public boolean esCortesia() { return cortesias > 0; }

    public String metodo() {
        if (totalCentavos == 0) {
            return "Cortesía";
        }
        if (efectivoCentavos > 0 && tarjetaCentavos > 0) {
            return "Combinado";
        }
        return tarjetaCentavos > 0 ? "Tarjeta" : "Efectivo";
    }
}
