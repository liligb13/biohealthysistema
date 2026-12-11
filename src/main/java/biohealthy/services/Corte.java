package biohealthy.services;

import biohealthy.models.Cobro;
import biohealthy.models.Dinero;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public record Corte(int cobros, int cortesias, long total, long efectivo, long tarjeta, long comisiones,
                    int cobrosEfectivo, int cobrosTarjeta, int cobrosCombinados, long efectivoCombinado,
                    long tarjetaCombinada, long efectivoSimple, long tarjetaSimple,
                    List<Linea> porMedico) {
    public record Linea(long medicoId, String medico, String color, int cobros, long ingreso, long comision) {
        public long clinica() { return ingreso - comision; }
        public String ingresoTexto() { return Dinero.texto(ingreso); }
        public String comisionTexto() { return Dinero.texto(comision); }
        public String clinicaTexto() { return Dinero.texto(clinica()); }
    }

    public static Corte de(List<Cobro> lista) {
        Map<Long, Linea> medicos = new LinkedHashMap<>();
        int cortesias = 0;
        long total = 0;
        long efectivo = 0;
        long tarjeta = 0;
        long comisiones = 0;
        int cobrosEfectivo = 0;
        int cobrosTarjeta = 0;
        int cobrosCombinados = 0;
        long efectivoCombinado = 0;
        long tarjetaCombinada = 0;
        long efectivoSimple = 0;
        long tarjetaSimple = 0;
        for (Cobro c : lista) {
            total += c.totalCentavos();
            efectivo += c.efectivoCentavos();
            tarjeta += c.tarjetaCentavos();
            comisiones += c.comisionCentavos();
            cortesias += c.cortesias();
            if (c.efectivoCentavos() > 0 && c.tarjetaCentavos() > 0) {
                cobrosCombinados++;
                efectivoCombinado += c.efectivoCentavos();
                tarjetaCombinada += c.tarjetaCentavos();
            } else if (c.tarjetaCentavos() > 0) {
                cobrosTarjeta++;
                tarjetaSimple += c.tarjetaCentavos();
            } else if (c.efectivoCentavos() > 0) {
                cobrosEfectivo++;
                efectivoSimple += c.efectivoCentavos();
            }
            medicos.merge(c.medicoId(),
                    new Linea(c.medicoId(), c.medicoNombre(), c.medicoColor(), 1, c.totalCentavos(), c.comisionCentavos()),
                    (a, b) -> new Linea(a.medicoId(), a.medico(), a.color(), a.cobros() + 1, a.ingreso() + b.ingreso(),
                            a.comision() + b.comision()));
        }
        return new Corte(lista.size(), cortesias, total, efectivo, tarjeta, comisiones, cobrosEfectivo,
                cobrosTarjeta, cobrosCombinados, efectivoCombinado, tarjetaCombinada,
                efectivoSimple, tarjetaSimple, new ArrayList<>(medicos.values()));
    }

    public long clinica() { return total - comisiones; }
    public long iva() { return total - Math.round(total / 1.16); }
    public String totalTexto() { return Dinero.texto(total); }
    public String efectivoTexto() { return Dinero.texto(efectivo); }
    public String tarjetaTexto() { return Dinero.texto(tarjeta); }
    public String efectivoCombinadoTexto() { return Dinero.texto(efectivoCombinado); }
    public String tarjetaCombinadaTexto() { return Dinero.texto(tarjetaCombinada); }
    public String efectivoSimpleTexto() { return Dinero.texto(efectivoSimple); }
    public String tarjetaSimpleTexto() { return Dinero.texto(tarjetaSimple); }
    public String comisionesTexto() { return Dinero.texto(comisiones); }
    public String clinicaTexto() { return Dinero.texto(clinica()); }
    public String ivaTexto() { return Dinero.texto(iva()); }
}
